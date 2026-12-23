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

package com.davils.kortex.controlplane.internal.fleet

import com.davils.kortex.controlplane.fixture.FIRST
import com.davils.kortex.controlplane.fixture.SECOND
import com.davils.kortex.controlplane.fixture.fleetOf
import com.davils.kortex.controlplane.fixture.instanceOf
import com.davils.kortex.network.api.controlplane.model.ControlPlaneFleetCondition
import com.davils.kortex.network.api.controlplane.model.ControlPlaneInstance
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private const val THIRD: String = "third"
private const val EARLY: Long = 1_000L
private const val LATE: Long = 2_000L

private fun ControlPlaneInstance.leaving(isTerminating: Boolean): ControlPlaneInstance =
    copy(status = status.copy(terminating = isTerminating, draining = !isTerminating))

private fun conditionOf(replicas: Int, minReady: Int, members: List<ControlPlaneInstance>): ControlPlaneFleetCondition {
    val fleet = fleetOf(replicas = replicas, minReady = minReady)
    return statusOf(fleet = fleet, members = members, slices = emptyList(), now = EARLY).condition
}

class FleetsTest : FunSpec({
    context("the condition of a fleet") {
        test("follows how many instances are ready and registered against how many are wanted and needed") {
            val ready = listOf(instanceOf(FIRST), instanceOf(SECOND))
            val starting = ready + instanceOf(THIRD, isReady = false)
            conditionOf(replicas = 2, minReady = 1, members = ready) shouldBe ControlPlaneFleetCondition.MET
            conditionOf(replicas = 2, minReady = 2, members = starting) shouldBe ControlPlaneFleetCondition.SURPLUS
            conditionOf(replicas = 3, minReady = 2, members = starting) shouldBe ControlPlaneFleetCondition.DEGRADED
            conditionOf(replicas = 3, minReady = 3, members = starting) shouldBe ControlPlaneFleetCondition.UNAVAILABLE
            conditionOf(replicas = 1, minReady = 1, members = emptyList()) shouldBe
                ControlPlaneFleetCondition.UNAVAILABLE
            conditionOf(replicas = 0, minReady = 0, members = emptyList()) shouldBe ControlPlaneFleetCondition.MET
        }
    }

    context("the status of a fleet") {
        test("counts an instance that leaves neither as registered nor as ready") {
            val members = listOf(
                instanceOf(FIRST),
                instanceOf(SECOND).leaving(isTerminating = true),
                instanceOf(THIRD).leaving(isTerminating = false),
            )
            val status = statusOf(
                fleet = fleetOf(replicas = 3, minReady = 1),
                members = members,
                slices = emptyList(),
                now = EARLY,
            )
            listOf(status.registered, status.ready, status.draining, status.stale) shouldBe listOf(1, 1, 2, 0)
        }

        test("keeps the time it entered its condition until it enters another one") {
            val fleet = fleetOf(replicas = 2, minReady = 1)
            val one = listOf(instanceOf(FIRST))
            val degraded = statusOf(fleet = fleet, members = one, slices = emptyList(), now = EARLY)
            degraded.since shouldBe EARLY
            val known = fleet.copy(status = degraded)
            statusOf(fleet = known, members = one, slices = emptyList(), now = LATE) shouldBe degraded
            val both = one + instanceOf(SECOND)
            statusOf(fleet = known, members = both, slices = emptyList(), now = LATE).since shouldBe LATE
        }
    }

    context("a fleet") {
        test("never needs more ready instances than it wants") {
            isConsistent(fleetOf(replicas = 2, minReady = 2)) shouldBe true
            isConsistent(fleetOf(replicas = 2, minReady = 3)) shouldBe false
        }
    }
})
