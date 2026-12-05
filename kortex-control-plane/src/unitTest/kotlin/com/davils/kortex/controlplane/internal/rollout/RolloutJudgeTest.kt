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

import com.davils.kortex.controlplane.api.model.ControlPlaneRolloutPhase
import com.davils.kortex.controlplane.fixture.CALLS
import com.davils.kortex.controlplane.fixture.HALF
import com.davils.kortex.controlplane.fixture.INTERVAL_SECONDS
import com.davils.kortex.controlplane.fixture.judged
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.io.bytestring.encodeToByteString

private const val DEFAULT_INTERVAL_SECONDS: Int = 61

class RolloutJudgeTest : FunSpec({
    context("a rollout whose canary answers as well as the old version") {
        test("advances step by step once each interval had enough calls") {
            judged { given ->
                given.sampled(stable = 0, canaryErrors = 0, calls = 0)
                given.after(seconds = 0).status?.step shouldBe 0
                given.sampled(stable = 0, canaryErrors = 0, calls = CALLS)
                val advanced = given.after(seconds = INTERVAL_SECONDS + 1)
                advanced.status?.step shouldBe 1
                advanced.status?.weight shouldBe HALF
            }
        }
    }

    context("a rollout whose canary fails more often") {
        test("falls back to the old version after its limit of failed intervals") {
            judged { given ->
                given.sampled(stable = 0, canaryErrors = 0, calls = 0)
                given.after(seconds = 0)
                given.sampled(stable = 0, canaryErrors = CALLS / 2, calls = CALLS)
                given.after(seconds = INTERVAL_SECONDS + 1).status?.failures shouldBe 1
                given.sampled(stable = 0, canaryErrors = CALLS, calls = CALLS * 2)
                val fallen = given.after(seconds = INTERVAL_SECONDS + 1)
                fallen.status?.phase shouldBe ControlPlaneRolloutPhase.ROLLEDBACK
                fallen.status?.weight shouldBe 0
                given.judge.tick(given.fence)
            }
        }
    }
    context("a rollout whose judge fails over to another leader") {
        test("keeps its step and its failures, restarts its window and still falls back at the limit") {
            judged { given ->
                given.sampled(stable = 0, canaryErrors = 0, calls = 0)
                given.after(seconds = 0)
                given.sampled(stable = 0, canaryErrors = CALLS / 2, calls = CALLS)
                given.after(seconds = INTERVAL_SECONDS + 1).status?.failures shouldBe 1
                val successor = given.successor()
                given.sampled(stable = 0, canaryErrors = CALLS, calls = CALLS * 2)
                val taken = given.after(seconds = INTERVAL_SECONDS + 1, by = successor)
                taken.status?.failures shouldBe 1
                taken.status?.phase shouldBe ControlPlaneRolloutPhase.PROGRESSING
                given.sampled(stable = 0, canaryErrors = CALLS * 2, calls = CALLS * 3)
                val fallen = given.after(seconds = INTERVAL_SECONDS + 1, by = successor)
                fallen.status?.phase shouldBe ControlPlaneRolloutPhase.ROLLEDBACK
            }
        }
    }

    context("a rollout the judge cannot decide on yet") {
        test("is kept while too few calls reached its canary, after a restart and while etcd fails") {
            judged { given ->
                given.sampled(stable = 0, canaryErrors = 0, calls = CALLS)
                given.after(seconds = 0)
                given.sampled(stable = 0, canaryErrors = 0, calls = CALLS + 1)
                given.after(seconds = INTERVAL_SECONDS + 1).status?.step shouldBe 0
                given.sampled(stable = 0, canaryErrors = 0, calls = 1)
                given.after(seconds = INTERVAL_SECONDS + 1).status?.step shouldBe 0
                given.parts.client.kv.put(
                    key = "/kortex/registry/signals/broken".encodeToByteString(),
                    value = "not json".encodeToByteString(),
                )
                given.etcd.isBroken = true
                given.judge.tick(given.fence)
                given.etcd.isBroken = false
                given.after(seconds = INTERVAL_SECONDS + 1).status?.step shouldBe 0
            }
        }

        test("starts a rollout without a status or an analysis by the defaults of the document") {
            judged(isBare = true) { given ->
                given.sampled(stable = 0, canaryErrors = 0, calls = 0)
                given.after(seconds = 0).status shouldBe null
                given.sampled(stable = 0, canaryErrors = 0, calls = CALLS)
                given.after(seconds = DEFAULT_INTERVAL_SECONDS).status?.step shouldBe 1
            }
        }
    }
})
