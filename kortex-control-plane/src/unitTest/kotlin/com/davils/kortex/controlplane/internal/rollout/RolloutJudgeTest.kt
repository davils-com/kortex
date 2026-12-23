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

import com.davils.kollect.core.meterRegistry
import com.davils.kollect.core.snapshot.GaugePoint
import com.davils.kortex.controlplane.ControlPlaneEvent
import com.davils.kortex.controlplane.fixture.CALLS
import com.davils.kortex.controlplane.fixture.HALF
import com.davils.kortex.controlplane.fixture.INTERVAL_SECONDS
import com.davils.kortex.controlplane.fixture.awaitThat
import com.davils.kortex.controlplane.fixture.judged
import com.davils.kortex.controlplane.internal.registry.Fence
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRolloutPhase
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.io.bytestring.encodeToByteString
import kotlin.time.Duration.Companion.seconds

private const val DEFAULT_INTERVAL_SECONDS: Int = 61
private const val WEIGHT_METER: String = "kortex.controlplane.rollout.weight"

class RolloutJudgeTest : FunSpec({
    context("a rollout whose canary answers as well as the old version") {
        test("advances step by step once each interval had enough calls") {
            judged { given ->
                val meters = meterRegistry()
                meters.observeRollouts(given.parts.rolloutCache)
                given.sampled(stable = 0, canaryErrors = 0, calls = 0)
                given.after(seconds = 0).status?.step shouldBe 0
                given.sampled(stable = 0, canaryErrors = 0, calls = CALLS)
                val advanced = given.after(seconds = INTERVAL_SECONDS + 1)
                advanced.status?.step shouldBe 1
                advanced.status?.weight shouldBe HALF
                awaitThat {
                    val cache = given.parts.rolloutCache
                    val held = cache.snapshot.items.values
                    held.single().status?.weight == HALF
                }
                val families = meters.snapshot().families
                val family = families.single { found -> found.descriptor.name.value == WEIGHT_METER }
                family.points.map { point -> (point as GaugePoint).value } shouldBe listOf(HALF.toDouble())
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
                val events = mutableListOf<ControlPlaneEvent>()
                val stale = Fence(key = "/kortex/test/stale".encodeToByteString(), revision = 1L)
                given.clock.now += (INTERVAL_SECONDS + 1).seconds
                given.judge.tick(stale)
                val successor = given.successor(report = { event -> events += event })
                given.sampled(stable = 0, canaryErrors = CALLS, calls = CALLS * 2)
                val taken = given.after(seconds = INTERVAL_SECONDS + 1, by = successor)
                taken.status?.failures shouldBe 1
                taken.status?.phase shouldBe ControlPlaneRolloutPhase.PROGRESSING
                given.sampled(stable = 0, canaryErrors = CALLS * 2, calls = CALLS * 3)
                val fallen = given.after(seconds = INTERVAL_SECONDS + 1, by = successor)
                fallen.status?.phase shouldBe ControlPlaneRolloutPhase.ROLLEDBACK
                events.single().shouldBeInstanceOf<ControlPlaneEvent.RolloutTransitioned>().phase shouldBe
                    ControlPlaneRolloutPhase.ROLLEDBACK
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
                val meters = meterRegistry()
                meters.observeRollouts(given.parts.rolloutCache)
                val families = meters.snapshot().families
                val family = families.single { found -> found.descriptor.name.value == WEIGHT_METER }
                family.points.map { point -> (point as GaugePoint).value } shouldBe listOf(0.0)
                given.sampled(stable = 0, canaryErrors = 0, calls = 0)
                given.after(seconds = 0).status shouldBe null
                given.sampled(stable = 0, canaryErrors = 0, calls = CALLS)
                given.after(seconds = DEFAULT_INTERVAL_SECONDS).status?.step shouldBe 1
            }
        }
    }
})
