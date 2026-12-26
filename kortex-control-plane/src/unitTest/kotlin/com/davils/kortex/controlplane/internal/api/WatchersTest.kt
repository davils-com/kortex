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

package com.davils.kortex.controlplane.internal.api

import com.davils.kortex.controlplane.ControlPlaneEvent
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

private const val PAYMENTS: String = "spiffe://kortex.test/service/payments"
private const val AI: String = "spiffe://kortex.test/service/ai"
private const val ORDERS: String = "spiffe://kortex.test/service/orders"
private const val REPORTS: String = "spiffe://kortex.test/service/reports"
private const val MOST: Int = 8
private const val HALF: Int = 4
private const val QUARTER: Int = 2
private const val INSTANCES: Int = 3
private const val PER_INSTANCE: Int = 2
private const val FIRST: String = "1"

private val names: List<String> = List(INSTANCES) { index -> "instance-$index" }

private fun Watchers.started(service: String, instance: String): WatchSlot? {
    val slot = enter(service = service, instance = instance)
    slot?.start()
    return slot
}

class WatchersTest : FunSpec({
    context("the watches a control plane holds") {
        test("are counted for each instance, so that a service grows without losing one") {
            val watchers = Watchers(maxPerInstance = PER_INSTANCE)
            names.forEach { name ->
                repeat(PER_INSTANCE) { watchers.started(service = PAYMENTS, instance = name).shouldNotBeNull() }
                watchers.started(service = PAYMENTS, instance = name).shouldBeNull()
            }
            watchers.heldBy(PAYMENTS) shouldBe INSTANCES * PER_INSTANCE
        }

        test("are half of them for one service, a quarter for each other one and none past the limit") {
            val time = TestTimeSource()
            val reported = mutableListOf<ControlPlaneEvent>()
            val watchers = Watchers(maxWatches = MOST, timeSource = time, report = reported::add)
            val heldOf = { service: String ->
                val slots = List(MOST) { index -> watchers.started(service = service, instance = "instance-$index") }
                slots.count { slot -> slot != null }
            }
            heldOf(PAYMENTS) shouldBe HALF
            heldOf(AI) shouldBe QUARTER
            heldOf(ORDERS) shouldBe QUARTER
            heldOf(REPORTS) shouldBe 0
            reported.map(ControlPlaneEvent::toString) shouldBe listOf("WatchLimitReached($PAYMENTS, limit=$MOST)")
            time += Watchers.REPORT_INTERVAL
            watchers.started(service = REPORTS, instance = FIRST).shouldBeNull()
            reported.size shouldBe 2
        }

        test("are refused altogether with a limit of zero") {
            val watchers = Watchers(maxPerInstance = 0)
            watchers.started(service = PAYMENTS, instance = FIRST).shouldBeNull()
            watchers.heldBy(PAYMENTS) shouldBe 0
        }

        test("free their place once when they end") {
            val watchers = Watchers(maxPerInstance = 1)
            val slot = watchers.started(service = PAYMENTS, instance = FIRST).shouldNotBeNull()
            watchers.leave(slot)
            watchers.leave(slot)
            watchers.heldBy(PAYMENTS) shouldBe 0
            watchers.started(service = PAYMENTS, instance = FIRST).shouldNotBeNull()
            watchers.started(service = PAYMENTS, instance = FIRST).shouldBeNull()
        }

        test("free their place when they never began, but not while they run") {
            val time = TestTimeSource()
            val watchers = Watchers(maxPerInstance = PER_INSTANCE, timeSource = time)
            watchers.started(service = PAYMENTS, instance = FIRST).shouldNotBeNull()
            watchers.enter(service = PAYMENTS, instance = FIRST).shouldNotBeNull()
            time += Watchers.PATIENCE
            watchers.started(service = PAYMENTS, instance = FIRST).shouldBeNull()
            time += 1.seconds
            watchers.started(service = PAYMENTS, instance = FIRST).shouldNotBeNull()
            watchers.started(service = PAYMENTS, instance = FIRST).shouldBeNull()
            watchers.heldBy(PAYMENTS) shouldBe PER_INSTANCE
        }
    }
})
