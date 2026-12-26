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

package com.davils.kortex.example.payment

import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.core.coordination.CoordinationFailure
import com.davils.kortex.core.coordination.Fence
import com.davils.kortex.core.coordination.Leadership
import com.davils.kortex.example.payment.fixture.MemoryCoordination
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.time.Duration.Companion.seconds

private const val LEASE: String = "payment-order-0001"
private const val NAME: String = "booking"

private fun TestScope.leading(shared: MemoryCoordination, holder: String, fences: MutableList<Fence>): Job =
    backgroundScope.launch {
        val campaign = shared.campaign(lease = LEASE, holder = holder, ttl = 10.seconds)
        campaign.filterIsInstance<Leadership.Leading>().collect { held -> fences += held.fence }
    }

class MemoryCoordinationTest : FunSpec({
    context("the coordination in memory") {
        test("lets campaigns of one holder share a tenure that ends with the first of them, like the control plane") {
            runTest {
                val shared = MemoryCoordination()
                val fences = mutableListOf<Fence>()
                val first = leading(shared, holder = "payment-1", fences = fences)
                val _ = leading(shared, holder = "payment-1", fences = fences)
                val _ = leading(shared, holder = "payment-2", fences = fences)
                testScheduler.runCurrent()
                fences.size shouldBe 2
                val held = fences.first()
                fences.last() shouldBe held
                first.cancelAndJoin()
                testScheduler.runCurrent()
                fences.last() shouldNotBe held
                val written = shared.save(lease = LEASE, fence = held, key = NAME, value = "late")
                written shouldBe Outcome.Failure(CoordinationFailure.Fenced)
            }
        }
    }
})
