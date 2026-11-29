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

package com.davils.kortex.agent.internal

import com.davils.kapi.runtime.client.stream.StreamEvent
import com.davils.kortex.agent.fixture.FakeAccess
import com.davils.kortex.agent.fixture.FakeEndpoints
import com.davils.kortex.agent.fixture.policyOf
import com.davils.kortex.agent.fixture.sliceOf
import com.davils.kortex.agent.fixture.withFakes
import com.davils.kortex.controlplane.api.client.ControlPlaneAccessClient
import com.davils.kortex.controlplane.api.client.ControlPlaneEndpointsClient
import com.davils.kortex.controlplane.api.model.ControlPlaneAccessPolicyEvent
import com.davils.kortex.controlplane.api.model.ControlPlaneEndpointSlice
import com.davils.kortex.controlplane.api.model.ControlPlaneEndpointSliceEvent
import com.davils.kortex.controlplane.api.model.ControlPlaneEventType
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val ORDERS: String = "orders"
private const val PAYMENTS: String = "payments"
private const val BILLING: String = "billing"
private const val SPEC_TIMEOUT: Long = 60_000L
private const val SEEN_AFTER_RUN: Int = 6

private fun eventOf(type: ControlPlaneEventType, name: String?, resource: ControlPlaneEndpointSlice? = null) =
    ControlPlaneEndpointSliceEvent(type = type, resourceVersion = 8L, name = name, resource = resource)

class InformerTest : FunSpec({
    timeout = SPEC_TIMEOUT

    context("an informer") {
        test("lists, follows the changes until the watch is cancelled, and lists again after a refusal") {
            val changes = listOf(
                eventOf(ControlPlaneEventType.PUT, BILLING, sliceOf(BILLING, "b1")),
                eventOf(ControlPlaneEventType.DELETED, ORDERS),
                eventOf(ControlPlaneEventType.CANCELLED, null),
                eventOf(ControlPlaneEventType.PUT, PAYMENTS, sliceOf(PAYMENTS)),
            )
            val fake = FakeEndpoints(slices = listOf(sliceOf(ORDERS, "o1"), sliceOf(PAYMENTS, "p1")), changes = changes)
            fake.refusals = 1
            withFakes(endpoints = fake) { api ->
                val seen = mutableListOf<Set<String>>()
                val informer = Informer(slicesOf(ControlPlaneEndpointsClient(api)), 50.milliseconds) { items ->
                    seen += items.keys
                }
                informer.follow()
                informer.isSynced shouldBe false
                informer.follow()
                informer.isSynced shouldBe true
                fake.watchedAfter shouldBe FakeEndpoints.LISTED_VERSION
                seen shouldBe listOf(
                    setOf(ORDERS, PAYMENTS),
                    setOf(ORDERS, PAYMENTS, BILLING),
                    setOf(PAYMENTS, BILLING),
                )
                val running = launch { informer.run() }
                withTimeout(10.seconds) {
                    while (seen.size < SEEN_AFTER_RUN) delay(20.milliseconds)
                }
                running.cancel()
            }
        }

        test("keeps running when its source fails") {
            var calls = 0
            val source = Source<String>(list = {
                calls += 1
                error("unreachable")
            }, watch = { flow { } })
            val informer = Informer(source, 10.milliseconds) { }
            val running = launch { informer.run() }
            withTimeout(10.seconds) {
                while (calls < 2) delay(10.milliseconds)
            }
            running.cancel()
            informer.isSynced shouldBe false
        }
    }

    context("an informer of the access policies") {
        test("lists after a refusal and follows the changes") {
            val changes = listOf(
                ControlPlaneAccessPolicyEvent(
                    type = ControlPlaneEventType.PUT,
                    resourceVersion = 4L,
                    name = "billing-to-orders",
                    resource = policyOf(target = ORDERS, source = BILLING),
                ),
            )
            val fake = FakeAccess(policies = listOf(policyOf(target = ORDERS, source = PAYMENTS)), changes = changes)
            fake.refusals = 1
            withFakes(access = fake) { api ->
                val seen = mutableListOf<Int>()
                val informer = Informer(policiesOf(ControlPlaneAccessClient(api)), 50.milliseconds) { items ->
                    seen += items.size
                }
                informer.follow()
                informer.follow()
                seen shouldBe listOf(1, 2)
            }
        }
    }

    context("an event of a watch") {
        test("puts a resource, deletes a name, and loses the watch otherwise") {
            val slice = sliceOf(ORDERS)
            (seenOf(ControlPlaneEventType.PUT, ORDERS, slice) as Seen.Put).resource shouldBe slice
            val deleted = seenOf<ControlPlaneEndpointSlice>(ControlPlaneEventType.DELETED, ORDERS, null)
            (deleted as Seen.Deleted).name shouldBe ORDERS
            seenOf<ControlPlaneEndpointSlice>(ControlPlaneEventType.PUT, ORDERS, null) shouldBe Seen.Lost
            seenOf(ControlPlaneEventType.CANCELLED, ORDERS, slice) shouldBe Seen.Lost
            seenOf(ControlPlaneEventType.PUT, null, slice) shouldBe Seen.Lost
            appliedOf(mapOf(ORDERS to 1), Seen.Lost) shouldBe mapOf(ORDERS to 1)
            seenOf<String, String>(
                StreamEvent.Malformed("broken"),
            ) { value -> Seen.Put(name = ORDERS, resource = value) } shouldBe Seen.Lost
        }
    }
})
