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

package com.davils.kortex.controlplane.internal.controller

import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.controlplane.fixture.FIRST
import com.davils.kortex.controlplane.fixture.HALF
import com.davils.kortex.controlplane.fixture.ORDERS
import com.davils.kortex.controlplane.fixture.PAYMENTS
import com.davils.kortex.controlplane.fixture.SECOND
import com.davils.kortex.controlplane.fixture.Ticking
import com.davils.kortex.controlplane.fixture.awaitThat
import com.davils.kortex.controlplane.fixture.instanceOf
import com.davils.kortex.controlplane.fixture.withCaches
import com.davils.kortex.controlplane.fixture.withParts
import com.davils.kortex.controlplane.internal.api.Parts
import com.davils.kortex.controlplane.internal.registry.Fence
import com.davils.kortex.controlplane.internal.rollout.abortedOf
import com.davils.kortex.controlplane.internal.rollout.startOf
import com.davils.kortex.network.api.controlplane.model.ControlPlaneEndpointSlice
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMetadata
import com.davils.kortex.network.api.controlplane.model.ControlPlaneOrigin
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRollout
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRolloutStep
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.io.bytestring.encodeToByteString
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val SPEC_TIMEOUT: Long = 60_000L

private val patience = 20.seconds
private val poll = 100.milliseconds
private val outage = 2.seconds
private val leadership = 2.seconds
private const val CELL: String = "default"

private const val SERVICES: Int = 12
private const val CANARY: String = "2.0.0"

private val churn = 50.milliseconds
private val origin = ControlPlaneOrigin(cell = CELL, region = CELL)
private val undamped = DampeningPolicy(staleRetention = 2.minutes, maxRemovalFraction = 1.0, panicThreshold = 1.0)

private fun Parts.controllerOf(clock: Clock = Clock.System): EndpointController = EndpointController(
    client = client,
    instances = instances,
    slices = endpointSlices,
    leadership = leadership,
    origin = origin,
    clock = clock,
    policy = undamped,
    caches = ControllerCaches(instances = instanceCache, slices = sliceCache, rollouts = rolloutCache),
)

private fun Parts.slicesOf(service: String): List<ControlPlaneEndpointSlice> {
    val slices = sliceCache.snapshot.items.values
    return slices.filter { slice -> slice.service == service }
}

private suspend fun Parts.restless() {
    var turn = 0
    while (true) {
        val stored = checkNotNull(instances.get(FIRST).getOrNull()).resource
        turn += 1
        instances.put(stored.copy(status = stored.status.copy(ready = turn % 2 == 0)))
        delay(churn)
    }
}

private suspend fun whileRestless(clock: Clock = Clock.System, block: suspend (Parts) -> Unit) = withCaches { parts ->
    parts.instances.put(instanceOf(FIRST))
    val running = listOf(launch { parts.controllerOf(clock).run() }, launch { parts.restless() })
    try {
        block(parts)
    } finally {
        withContext(NonCancellable) { running.forEach { job -> job.cancelAndJoin() } }
    }
}

class EndpointControllerTest : FunSpec({
    timeout = SPEC_TIMEOUT

    context("the endpoint controller") {
        test(
            "keeps one slice of the ready instances per service as its elected leader, through an outage of etcd",
        ) {
            withParts { parts, broken ->
                fun controller() = EndpointController(
                    client = parts.client,
                    instances = parts.instances,
                    slices = parts.endpointSlices,
                    leadership = leadership,
                    origin = ControlPlaneOrigin(cell = CELL, region = CELL),
                    clock = Clock.System,
                    policy = DampeningPolicy(staleRetention = Duration.ZERO, maxRemovalFraction = 1.0),
                )

                suspend fun endpointsOf(service: String): List<String>? {
                    val listed = parts.endpointSlices.list().getOrNull() ?: return null
                    val found = listed.items.filter { slice -> slice.service == service }
                    val names = found.flatMap { slice -> slice.endpoints.map { endpoint -> endpoint.instance } }
                    return names.ifEmpty { null }
                }
                coroutineScope {
                    val running = listOf(launch { controller().run() }, launch { controller().run() })
                    parts.instances.put(instanceOf(FIRST))
                    parts.instances.put(instanceOf(SECOND, isReady = false))
                    parts.instances.put(instanceOf(PAYMENTS, service = PAYMENTS))
                    withTimeout(patience) {
                        while (endpointsOf(ORDERS) != listOf(FIRST) || endpointsOf(PAYMENTS) == null) delay(poll)
                    }
                    val second = checkNotNull(parts.instances.get(SECOND).getOrNull()).resource
                    parts.instances.put(second.copy(status = second.status.copy(ready = true)))
                    withTimeout(patience) {
                        while (endpointsOf(ORDERS) != listOf(FIRST, SECOND)) delay(poll)
                    }
                    broken.isBroken = true
                    delay(outage)
                    broken.failing = setOf("txn")
                    delay(outage)
                    broken.isBroken = false
                    broken.failing = emptySet()
                    parts.instances.delete(PAYMENTS, null)
                    withTimeout(patience) {
                        while (endpointsOf(PAYMENTS) != null) delay(poll)
                    }
                    running.forEach { job -> job.cancel() }
                }
                val stopped = controller()
                val fenceKey = "/kortex/test/fence".encodeToByteString()
                val written = parts.client.kv.put(key = fenceKey, value = fenceKey)
                val held = written.header.revision
                val fence = Fence(key = fenceKey, revision = held)
                broken.failing = setOf("range")
                stopped.reconcile(fence)
                broken.failing = emptySet()
                broken.rangesBeforeFailure = 1
                stopped.reconcile(fence)
                broken.rangesBeforeFailure = 2
                stopped.reconcile(fence)
                broken.rangesBeforeFailure = Int.MAX_VALUE
                broken.failing = emptySet()
                stopped.reconcile(fence)
                endpointsOf(ORDERS) shouldBe listOf(FIRST, SECOND)
            }
        }
    }

    context("the endpoint controller while the instances of another service keep changing") {
        test("takes the traffic from an aborted rollout within its beat") {
            whileRestless { parts ->
                val rollout = ControlPlaneRollout(
                    metadata = ControlPlaneMetadata(name = PAYMENTS),
                    service = PAYMENTS,
                    canary = CANARY,
                    steps = listOf(ControlPlaneRolloutStep(weight = HALF)),
                )
                val put = parts.rollouts.put(rollout.copy(status = startOf(rollout)))
                val stored = checkNotNull(put.getOrNull())
                parts.instances.put(instanceOf(SECOND, service = PAYMENTS))
                awaitThat { parts.slicesOf(PAYMENTS).map { slice -> slice.split?.weight } == listOf(HALF) }
                parts.rollouts.put(checkNotNull(abortedOf(stored)))
                awaitThat { parts.slicesOf(PAYMENTS).map { slice -> slice.split?.weight } == listOf(0) }
            }
        }

        test("places the first instance of every new service") {
            whileRestless { parts ->
                val names = List(SERVICES) { index -> "service-$index" }
                names.forEach { name -> parts.instances.put(instanceOf(name, service = name)) }
                awaitThat { names.all { name -> parts.slicesOf(name).isNotEmpty() } }
            }
        }

        test("removes an endpoint whose retention ended although nothing of its service changes") {
            val clock = Ticking(Clock.System.now())
            whileRestless(clock) { parts ->
                parts.instances.put(instanceOf(SECOND, service = PAYMENTS))
                awaitThat { parts.slicesOf(PAYMENTS).isNotEmpty() }
                parts.instances.delete(SECOND, null)
                awaitThat { parts.slicesOf(PAYMENTS).any { slice -> slice.endpoints.all { it.conditions.stale } } }
                clock.now += 3.minutes
                awaitThat { parts.slicesOf(PAYMENTS).isEmpty() }
            }
        }
    }
})
