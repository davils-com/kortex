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

import com.davils.kortex.controlplane.internal.rollout.fixture.SplitMix
import com.davils.kortex.controlplane.internal.rollout.fixture.Traffic
import com.davils.kortex.controlplane.internal.rollout.fixture.played
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMetadata
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRollout
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRolloutAnalysis
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRolloutPhase
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRolloutStep
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.ints.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe

private const val ONE_PERCENT: Int = 100
private const val TEN_PERCENT: Int = 1_000
private const val HALF: Int = 5_000
private const val REQUESTS: Long = 60_000L
private const val BASE_RATE: Double = 0.001
private const val WORSE: Double = 0.02
private const val RUNS: Int = 50
private const val MOST_INTERVALS: Int = 30
private const val ROLLBACK_INTERVALS: Int = 2

private val rollout: ControlPlaneRollout = ControlPlaneRollout(
    metadata = ControlPlaneMetadata(name = "orders-2"),
    service = "orders",
    canary = "2.0.0",
    steps = listOf(
        ControlPlaneRolloutStep(weight = ONE_PERCENT),
        ControlPlaneRolloutStep(weight = TEN_PERCENT),
        ControlPlaneRolloutStep(weight = HALF),
    ),
    analysis = ControlPlaneRolloutAnalysis(),
)

class RolloutAcceptanceTest : FunSpec({
    context("a canary that answers two in a hundred calls more with a server error at one percent of the calls") {
        test("is rolled back within two intervals in every seeded run") {
            val bad = Traffic(requests = REQUESTS, stableRate = BASE_RATE, canaryRate = BASE_RATE + WORSE)
            repeat(RUNS) { seed ->
                val outcome = SplitMix(seed.toLong() + 1L).played(rollout, bad, MOST_INTERVALS)
                outcome.phase shouldBe ControlPlaneRolloutPhase.ROLLEDBACK
                outcome.intervals shouldBeLessThanOrEqual ROLLBACK_INTERVALS
            }
        }
    }

    context("a canary as healthy as the stable version") {
        test("is promoted in fifty seeded runs without a single false rollback") {
            val healthy = Traffic(requests = REQUESTS, stableRate = BASE_RATE, canaryRate = BASE_RATE)
            val outcomes = List(RUNS) { seed -> SplitMix(seed.toLong() + 1L).played(rollout, healthy, MOST_INTERVALS) }
            outcomes.count { outcome -> outcome.phase == ControlPlaneRolloutPhase.ROLLEDBACK } shouldBe 0
            outcomes.all { outcome -> outcome.phase == ControlPlaneRolloutPhase.PROMOTED } shouldBe true
        }
    }
})
