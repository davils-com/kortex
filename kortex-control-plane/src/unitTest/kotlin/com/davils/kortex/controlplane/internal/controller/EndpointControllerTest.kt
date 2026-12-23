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
import com.davils.kortex.controlplane.fixture.ORDERS
import com.davils.kortex.controlplane.fixture.PAYMENTS
import com.davils.kortex.controlplane.fixture.SECOND
import com.davils.kortex.controlplane.fixture.instanceOf
import com.davils.kortex.controlplane.fixture.withParts
import com.davils.kortex.controlplane.internal.registry.Fence
import com.davils.kortex.network.api.controlplane.model.ControlPlaneOrigin
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.io.bytestring.encodeToByteString
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val SPEC_TIMEOUT: Long = 60_000L

private val patience = 20.seconds
private val poll = 100.milliseconds
private val outage = 2.seconds
private val leadership = 2.seconds
private const val CELL: String = "default"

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
})
