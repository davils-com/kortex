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
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.controlplane.ControlPlaneEvent
import com.davils.kortex.controlplane.ControlPlaneFailure
import com.davils.kortex.controlplane.fixture.CALLS
import com.davils.kortex.controlplane.fixture.HALF
import com.davils.kortex.controlplane.fixture.INTERVAL_SECONDS
import com.davils.kortex.controlplane.fixture.Judged
import com.davils.kortex.controlplane.fixture.ORDERS
import com.davils.kortex.controlplane.fixture.Ticking
import com.davils.kortex.controlplane.fixture.awaitThat
import com.davils.kortex.controlplane.fixture.fenceOf
import com.davils.kortex.controlplane.fixture.judged
import com.davils.kortex.controlplane.fixture.withStoppedCaches
import com.davils.kortex.controlplane.internal.registry.Fence
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMetadata
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRollout
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRolloutPhase
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRolloutStep
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.io.bytestring.encodeToByteString
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds

private const val NEXT_CANARY: String = "3.0.0"
private const val DEFAULT_INTERVAL_SECONDS: Int = 61
private const val ROLLOUT: String = "orders-2"
private const val OTHER_ROLLOUT: String = "orders-3"
private const val WEIGHT_METER: String = "kortex.controlplane.rollout.weight"

private suspend fun Judged.stored(name: String): ControlPlaneRollout {
    val found = parts.rollouts.get(name)
    return checkNotNull(found.getOrNull()).resource
}

class RolloutJudgeTest : FunSpec({
    context("a rollout that was deleted while the cache of the leader still holds it") {
        test("is not written again") {
            val events = mutableListOf<ControlPlaneEvent>()
            val deleted = ControlPlaneRollout(
                metadata = ControlPlaneMetadata(name = "deleted"),
                service = ORDERS,
                canary = "2.0.0",
                steps = listOf(ControlPlaneRolloutStep(weight = HALF)),
            )
            withStoppedCaches(
                seen = { parts ->
                    parts.rollouts.put(deleted)
                    awaitThat { parts.rolloutCache.snapshot.items.size == 1 && parts.instanceCache.isSynced }
                },
            ) { parts ->
                parts.rollouts.delete(name = deleted.metadata.name, version = null)
                val judge = RolloutJudge(
                    rollouts = parts.rollouts,
                    rolloutCache = parts.rolloutCache,
                    instanceCache = parts.instanceCache,
                    signals = parts.signals,
                    clock = Clock.System,
                    report = { event -> events += event },
                )
                judge.tick(fenceOf(parts))
                parts.rollouts.get(deleted.metadata.name) shouldBe Outcome.Failure(ControlPlaneFailure.Missing)
            }
            events shouldBe emptyList()
        }
    }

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

    context("a rollout whose window begins") {
        test("anew with every term, so that a leader that returns does not skip the interval") {
            judged { given ->
                given.sampled(stable = 0, canaryErrors = 0, calls = 0)
                given.after(seconds = 0)
                given.judge.begin()
                given.after(seconds = INTERVAL_SECONDS + 1).status?.step shouldBe 0
                given.sampled(stable = 0, canaryErrors = 0, calls = CALLS)
                given.after(seconds = 1).status?.step shouldBe 0
                given.after(seconds = INTERVAL_SECONDS).status?.step shouldBe 1
            }
        }

        test("counts an instance from the first signals it stores after it, not from older ones") {
            judged { given ->
                given.sampled(stable = 0, canaryErrors = 0, calls = 0)
                val started = checkNotNull(
                    given.parts.rollouts
                        .put(given.stored(ROLLOUT))
                        .getOrNull(),
                )
                awaitThat { given.parts.rolloutCache.snapshot.items[ROLLOUT] == started }
                given.after(seconds = 0)
                given.sampled(stable = CALLS, canaryErrors = 0, calls = CALLS)
                given.after(seconds = 1)
                given.sampled(stable = CALLS, canaryErrors = CALLS / 2, calls = CALLS * 2)
                val analysis = checkNotNull(given.after(seconds = INTERVAL_SECONDS).status)
                analysis.failures shouldBe 1
                analysis.step shouldBe 0
            }
        }

        test("ends on time when the wall clock is set back") {
            judged { given ->
                val wall = Ticking(given.clock.now)
                val judge = given.successor(clock = wall)
                given.sampled(stable = 0, canaryErrors = 0, calls = 0)
                given.after(seconds = 0, by = judge)
                wall.now -= 1.hours
                given.sampled(stable = 0, canaryErrors = 0, calls = CALLS)
                given.after(seconds = INTERVAL_SECONDS + 1, by = judge).status?.step shouldBe 1
            }
        }
    }

    context("a rollout whose data the judge cannot use") {
        test("is judged by its errors when an instance stored latency bounds at the ends of the number range") {
            judged { given ->
                val latencies = """"latencyBounds":[-1.7E308,1.7E308],"latencyCounts":[0,1,0]"""
                val poisoned = """{"requests":$CALLS,"errors":0,$latencies}"""
                given.sampled(stable = 0, canaryErrors = 0, calls = 0)
                given.after(seconds = 0)
                given.sampled(stable = 0, canaryErrors = 0, calls = CALLS)
                given.parts.client.kv.put(
                    key = "/kortex/registry/signals/canary".encodeToByteString(),
                    value = poisoned.encodeToByteString(),
                )
                val status = checkNotNull(given.after(seconds = INTERVAL_SECONDS + 1).status)
                status.step shouldBe 1
                status.analyses.orEmpty().map { analysis -> analysis.canaryLatency } shouldBe listOf(null)
            }
        }

        test("is promoted after its last step when its stored step lies beyond that one") {
            judged { given ->
                val stored = given.stored(ROLLOUT)
                given.parts.rollouts.put(stored.copy(status = startOf(stored).copy(step = stored.steps.size + 1)))
                given.sampled(stable = 0, canaryErrors = 0, calls = 0)
                given.after(seconds = 0)
                given.sampled(stable = 0, canaryErrors = 0, calls = CALLS)
                val judged = given.after(seconds = INTERVAL_SECONDS + 1)
                judged.status?.phase shouldBe ControlPlaneRolloutPhase.PROMOTED
            }
        }

        test("holds up no other rollout when its judgement throws, and tells it once") {
            judged { given ->
                val events = mutableListOf<ControlPlaneEvent>()
                val judge = given.successor(report = { event ->
                    events += event
                    val isMoved = event is ControlPlaneEvent.RolloutTransitioned && event.rollout == ROLLOUT
                    check(!isMoved) { "The judgement of one rollout broke" }
                })
                val stored = given.stored(ROLLOUT)
                val single = stored.copy(steps = stored.steps.take(1))
                given.parts.rollouts.put(single)
                val other = single.copy(metadata = ControlPlaneMetadata(name = OTHER_ROLLOUT))
                given.parts.rollouts.put(other)
                awaitThat { OTHER_ROLLOUT in given.parts.rolloutCache.snapshot.items }
                given.sampled(stable = 0, canaryErrors = 0, calls = 0)
                given.after(seconds = 0, by = judge)
                given.sampled(stable = 0, canaryErrors = 0, calls = CALLS)
                given.after(seconds = INTERVAL_SECONDS + 1, by = judge)
                val promoted = given.stored(OTHER_ROLLOUT)
                promoted.status?.phase shouldBe ControlPlaneRolloutPhase.PROMOTED
                val failed = events.filterIsInstance<ControlPlaneEvent.LeaderWorkFailed>()
                failed.map { event -> event.subject } shouldBe listOf(ROLLOUT)
            }
        }
    }

    context("a judge that cannot read the signals of the instances") {
        test("tells it once and goes on when it can") {
            judged { given ->
                val events = mutableListOf<ControlPlaneEvent>()
                val judge = given.successor(report = { event -> events += event })
                given.etcd.isBroken = true
                repeat(2) { judge.tick(given.fence) }
                given.etcd.isBroken = false
                judge.tick(given.fence)
                events.map(Any::toString) shouldBe listOf("LeaderWorkFailed(${RolloutJudge.WORK})")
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

        test("measures another canary under the same name from its own start") {
            judged { given ->
                given.sampled(stable = 0, canaryErrors = 0, calls = 0)
                given.after(seconds = 0)
                given.sampled(stable = 0, canaryErrors = 0, calls = CALLS)
                val stored = given.stored(ROLLOUT)
                val changed = given.parts.rollouts.put(stored.copy(canary = NEXT_CANARY))
                val next = checkNotNull(changed.getOrNull())
                given.after(seconds = INTERVAL_SECONDS + 1)
                awaitThat { given.parts.rolloutCache.snapshot.items[ROLLOUT] == next }
                given.after(seconds = 0).status?.analyses shouldBe stored.status?.analyses
                given
                    .after(seconds = INTERVAL_SECONDS + 1)
                    .status
                    ?.analyses
                    ?.size shouldBe 1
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
