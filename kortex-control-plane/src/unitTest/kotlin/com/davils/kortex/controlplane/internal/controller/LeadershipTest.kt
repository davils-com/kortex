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

import com.davils.kollect.core.health.Health
import com.davils.kollect.core.health.HealthStatus
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

private const val WORK: String = "rollouts"
private const val DENIED: String = "PERMISSION_DENIED"

class LeadershipTest : FunSpec({
    context("the indicator of the leader") {
        test("is degraded once a piece of its work did not succeed for longer than its patience") {
            val time = TestTimeSource()
            val leadership = Leadership(patience = 30.seconds, timeSource = time)
            leadership.health() shouldBe Health.Up
            leadership.taken(listOf(WORK, "fleets"))
            time += 30.seconds
            leadership.health() shouldBe Health.Up
            leadership.worked("fleets")
            time += 1.milliseconds
            leadership.health().status shouldBe HealthStatus.Degraded
            leadership.worked(WORK)
            leadership.health() shouldBe Health.Up
            time += 31.seconds
            leadership.lost()
            leadership.worked(WORK)
            time += 31.seconds
            leadership.health() shouldBe Health.Up
        }

        test("is degraded while etcd refuses it the leadership and tells a reason only once") {
            val time = TestTimeSource()
            val leadership = Leadership(patience = 30.seconds, timeSource = time)
            leadership.refused(DENIED) shouldBe true
            leadership.refused(DENIED) shouldBe false
            leadership.health() shouldBe Health.Up
            time += 31.seconds
            leadership.refused("NO_SPACE") shouldBe true
            leadership.health().status shouldBe HealthStatus.Degraded
            leadership.admitted()
            leadership.health() shouldBe Health.Up
            leadership.refused(DENIED) shouldBe true
        }
    }
})
