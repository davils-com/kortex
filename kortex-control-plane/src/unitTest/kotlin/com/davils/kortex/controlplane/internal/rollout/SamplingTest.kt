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
package com.davils.kortex.controlplane.internal.rollout

import com.davils.kortex.controlplane.fixture.PAYMENTS
import com.davils.kortex.controlplane.fixture.awaitThat
import com.davils.kortex.controlplane.fixture.instanceOf
import com.davils.kortex.controlplane.fixture.withCaches
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.ints.shouldBeInRange
import io.kotest.matchers.shouldBe

private const val CROWD: Int = 200
private const val FEW: Int = 5
private const val SEED: String = "orders-2"
private const val LEAST_SAMPLED: Int = 15
private const val MOST_SAMPLED: Int = 50

class SamplingTest : FunSpec({
    context("the sample of the instances that report their signals during a rollout") {
        test("holds about thirty-two instances of a large version and every instance of a small one") {
            withCaches { parts ->
                val crowd = List(CROWD) { index -> instanceOf("orders-$index") }
                val few = List(FEW) { index -> instanceOf(name = "payments-$index", service = PAYMENTS) }
                (crowd + few).forEach { instance -> parts.instances.put(instance) }
                awaitThat { parts.instanceCache.snapshot.items.size == CROWD + FEW }
                val sampling = Sampling(parts.instanceCache)
                crowd.count { instance -> sampling.isSampled(instance, SEED) } shouldBeInRange
                    LEAST_SAMPLED..MOST_SAMPLED
                few.all { instance -> sampling.isSampled(instance, SEED) } shouldBe true
                sampling.isSampled(instanceOf(name = "unknown", service = "other"), SEED) shouldBe true
            }
        }
    }
})
