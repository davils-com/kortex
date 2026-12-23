/*
 * Copyright 2026 Davils
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
@file:OptIn(ExperimentalAtomicApi::class)

package com.davils.kortex.controlplane

import com.davils.kapi.runtime.client.stream.StreamEvent
import com.davils.konnect.core.port.Port
import com.davils.kore.core.identity.UuidV7
import com.davils.kortex.controlplane.etcd.Etcd
import com.davils.kortex.controlplane.fixture.CONTROL_PLANE
import com.davils.kortex.controlplane.fixture.LOOPBACK
import com.davils.kortex.controlplane.fixture.OPERATOR
import com.davils.kortex.controlplane.fixture.instanceOf
import com.davils.kortex.controlplane.fixture.withCaller
import com.davils.kortex.fixture.pki.TestPki
import com.davils.kortex.fixture.pki.meshServer
import com.davils.kortex.fixture.server.Docker
import com.davils.kortex.fixture.server.EtcdServer
import com.davils.kortex.network.api.controlplane.client.ControlPlaneEndpointsClient
import com.davils.kortex.network.api.controlplane.client.ControlPlaneInstancesClient
import com.davils.kortex.network.api.controlplane.model.ControlPlaneEndpointSliceEvent
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneListEndpointSlicesResult
import com.davils.kortex.network.api.controlplane.operation.ControlPlanePutInstanceResult
import com.davils.kortex.network.server.Server
import com.davils.kortex.testing.withTestService
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.comparables.shouldBeLessThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeout
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.incrementAndFetch
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

private const val SPEC_TIMEOUT: Long = 600_000L
private const val SERVICES: Int = 20
private const val PER_SERVICE: Int = 200
private const val WATCHING_PER_SERVICE: Int = 4
private const val WATCHES_PER_INSTANCE: Int = 4
private const val PARALLEL_PUTS: Int = 4
private const val MOST_ATTEMPTS: Int = 20
private const val TTL_SECONDS: Int = 300
private const val MOST_HEAP_BYTES: Long = 2L * 1024 * 1024 * 1024

private val propagation = 2.seconds
private val BACKOFF = 100.milliseconds
private val patience = 120.seconds

private fun serviceOf(index: Int): String = "service-$index"

private suspend fun <R> withSoakedControlPlane(pki: TestPki, block: suspend (Int) -> R): R =
    EtcdServer.start().use { etcd ->
        val tls = pki.meshServer(CONTROL_PLANE)
        val client = etcd.tls()
        withTestService(name = CONTROL_PLANE, configure = {
            kaddon {
                install(Server) {
                    drainTimeout = 1.seconds
                    mesh {
                        host = LOOPBACK
                        port = Port(0)
                        this.tls = tls
                    }
                }
                install(Etcd) { etcd.configure(this, client) }
                install(ControlPlane) {
                    trustDomain = pki.trustDomain.name
                    admin(pki.idOf(OPERATOR).text)
                    leadership = 2.seconds
                }
            }
        }) { tested -> block(checkNotNull(checkNotNull(tested.addon(Server)).meshPort)) }
    }

private suspend fun TestPki.registered(port: Int, service: String, count: Int) {
    withCaller(service, port) { clients ->
        val instances = ControlPlaneInstancesClient(clients.api(CONTROL_PLANE))
        val permits = Semaphore(PARALLEL_PUTS)
        coroutineScope {
            val puts = List(count) {
                async {
                    permits.withPermit {
                        val name = UuidV7.random().toString()
                        val instance = instanceOf(name = name, service = service, ttlSeconds = TTL_SECONDS)
                        var put = instances.putInstance(name, instance)
                        var attempts = 1
                        while (put !is ControlPlanePutInstanceResult.Ok && attempts < MOST_ATTEMPTS) {
                            delay(BACKOFF)
                            put = instances.putInstance(name, instance)
                            attempts += 1
                        }
                        put
                    }
                }
            }
            val refused = puts.awaitAll().filterNot { put -> put is ControlPlanePutInstanceResult.Ok }
            refused.map { put -> put::class.simpleName }.toSet() shouldBe emptySet()
        }
    }
}

private suspend fun ControlPlaneEndpointsClient.awaitBoth(
    since: Long,
    first: String,
    second: String,
    seen: () -> Unit,
) {
    var after = since
    var isSeen = false
    do {
        val events = watchEndpointSlicesStream(resourceVersion = after)
        val hit = events.firstOrNull { event ->
            val item = event as? StreamEvent.Item<ControlPlaneEndpointSliceEvent>
            val change = item?.value
            change?.let { found -> after = found.resourceVersion }
            val held = change?.resource?.endpoints.orEmpty()
            if (!isSeen && held.any { found -> found.instance == first }) {
                isSeen = true
                seen()
            }
            held.any { found -> found.instance == second }
        }
    } while (hit == null)
}

class SoakIntegrationTest : FunSpec({
    timeout = SPEC_TIMEOUT

    context("a control plane on etcd of three members with thousands of instances and hundreds of watches").config(
        enabledIf = { Docker.isAvailable },
    ) {
        test("hands a new instance to every watch within two seconds and stays within its heap") {
            val pki = TestPki.create()
            withSoakedControlPlane(pki) { port ->
                coroutineScope {
                    List(SERVICES) { index ->
                        launch { pki.registered(port = port, service = serviceOf(index), count = PER_SERVICE) }
                    }.forEach { job -> job.join() }
                }
                val marker = UuidV7.random().toString()
                val warm = UuidV7.random().toString()
                val since = pki.withCaller(serviceOf(0), port) { clients ->
                    val endpoints = ControlPlaneEndpointsClient(clients.api(CONTROL_PLANE))
                    val listed = endpoints.listEndpointSlices()
                    val ok = listed.shouldBeInstanceOf<ControlPlaneListEndpointSlicesResult.Ok>()
                    val revision = ok.body.resourceVersion
                    val instances = ControlPlaneInstancesClient(clients.api(CONTROL_PLANE))
                    instances.putInstance(warm, instanceOf(name = warm, service = serviceOf(0)))
                    revision
                }
                val seen = AtomicInt(0)
                val watchers = SERVICES * WATCHING_PER_SERVICE * WATCHES_PER_INSTANCE
                val everyone = CompletableDeferred<Unit>()
                val opened = AtomicInt(0)
                val allOpen = CompletableDeferred<Unit>()
                coroutineScope {
                    val watching = List(SERVICES * WATCHING_PER_SERVICE) { index ->
                        launch {
                            pki.withCaller(serviceOf(index % SERVICES), port) { clients ->
                                val endpoints = ControlPlaneEndpointsClient(clients.api(CONTROL_PLANE))
                                coroutineScope {
                                    repeat(WATCHES_PER_INSTANCE) {
                                        launch {
                                            endpoints.awaitBoth(since = since, first = warm, second = marker) {
                                                if (opened.incrementAndFetch() == watchers) allOpen.complete(Unit)
                                            }
                                            if (seen.incrementAndFetch() == watchers) everyone.complete(Unit)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    withTimeout(patience) { allOpen.await() }
                    val started = TimeSource.Monotonic.markNow()
                    pki.withCaller(serviceOf(0), port) { clients ->
                        val instances = ControlPlaneInstancesClient(clients.api(CONTROL_PLANE))
                        val put = instances.putInstance(marker, instanceOf(name = marker, service = serviceOf(0)))
                        put.shouldBeInstanceOf<ControlPlanePutInstanceResult.Ok>()
                    }
                    val written = started.elapsedNow()
                    withTimeout(patience) { everyone.await() }
                    withClue("The instance was written after $written") {
                        started.elapsedNow() shouldBeLessThan propagation
                    }
                    watching.forEach { job -> job.join() }
                }
                System.gc()
                val runtime = Runtime.getRuntime()
                val used = runtime.totalMemory() - runtime.freeMemory()
                used shouldBeLessThan MOST_HEAP_BYTES
            }
        }
    }
})
