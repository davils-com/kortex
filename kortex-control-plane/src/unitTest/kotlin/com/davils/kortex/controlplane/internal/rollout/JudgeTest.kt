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

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.controlplane.ControlPlaneFailure
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMetadata
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRollout
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRolloutAnalysis
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRolloutAnalysisResultVerdict
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRolloutPhase
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRolloutStep
import com.davils.kortex.network.api.controlplane.model.ControlPlaneSignals
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.doubles.plusOrMinus
import io.kotest.matchers.shouldBe
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val TENTH: Int = 1_000
private const val HALF: Int = 5_000
private const val ALL: Int = 10_000
private const val PAUSE_SECONDS: Int = 60
private const val MANY: Long = 1_000L
private const val DEFAULT_REQUESTS: Long = 100L
private const val DEFAULT_INCREASE: Double = 0.005
private const val HALF_RATE: Double = 0.5
private const val MANY_ERRORS: Long = 10L
private const val FEW_ERRORS: Long = 5L
private const val BURNING_ERRORS: Long = 20L
private const val DEFAULT_INCONCLUSIVE: Int = 5
private const val DEFAULT_PERCENTILE: Double = 0.99
private const val KEPT: Int = 32
private const val TOLERANCE: Double = 0.001
private const val STRICT_OBJECTIVE: Double = 0.9
private const val NINETY_FIVE: Double = 0.95
private const val NEARLY_ALL: Double = 0.9999
private const val Z_95: Double = 1.6449
private const val Z_99: Double = 2.3263
private const val Z_9999: Double = 3.7190

private val BOUNDS: List<Double> = listOf(0.1, 0.5, 1.0)

private val analysis: ControlPlaneRolloutAnalysis =
    ControlPlaneRolloutAnalysis(minRequests = MANY, failureLimit = 2, maxErrorIncrease = DEFAULT_INCREASE)

private val rollout: ControlPlaneRollout = ControlPlaneRollout(
    metadata = ControlPlaneMetadata(name = "orders-2"),
    service = "orders",
    canary = "2.0.0",
    steps = listOf(
        ControlPlaneRolloutStep(weight = TENTH, pauseSeconds = PAUSE_SECONDS),
        ControlPlaneRolloutStep(weight = HALF),
    ),
    analysis = analysis,
)

class JudgeTest : FunSpec({
    context("the verdict of an interval") {
        test("is inconclusive until the canary served enough calls") {
            verdictOf(
                canary = Totals(requests = MANY - 1, errors = 0),
                stable = Totals(requests = MANY, errors = 0),
                analysis = analysis,
            ) shouldBe Verdict.Inconclusive
        }

        test("fails a canary that burns its budget too fast or is slower at the percentile than allowed") {
            verdictOf(
                canary = Totals(requests = MANY, errors = BURNING_ERRORS),
                stable = Totals(requests = MANY, errors = BURNING_ERRORS),
                analysis = analysis,
            ) shouldBe Verdict.Fail
            val slow = Totals(requests = MANY, errors = 0, bounds = BOUNDS, latencies = listOf(0L, 0L, MANY, 0L))
            val fast = Totals(requests = MANY, errors = 0, bounds = BOUNDS, latencies = listOf(MANY, 0L, 0L, 0L))
            verdictOf(canary = slow, stable = fast, analysis = analysis) shouldBe Verdict.Fail
            verdictOf(canary = fast, stable = slow, analysis = analysis) shouldBe Verdict.Advance
            verdictOf(canary = fast, stable = Totals.NONE, analysis = analysis) shouldBe Verdict.Advance
        }

        test("fails a canary whose share of errors rose by more than allowed, and advances one that did not") {
            verdictOf(
                canary = Totals(requests = MANY, errors = MANY_ERRORS),
                stable = Totals(requests = MANY, errors = 0),
                analysis = analysis,
            ) shouldBe Verdict.Fail
            verdictOf(
                canary = Totals(requests = MANY, errors = FEW_ERRORS),
                stable = Totals(requests = MANY, errors = 1),
                analysis = analysis,
            ) shouldBe Verdict.Advance
            verdictOf(
                canary = Totals(requests = MANY, errors = 1),
                stable = Totals.NONE,
                analysis = analysis,
            ) shouldBe Verdict.Advance
        }

        test("takes the defaults of the document when the analysis names none") {
            val defaults = ControlPlaneRolloutAnalysis()
            defaults.leastRequests shouldBe DEFAULT_REQUESTS
            defaults.mostErrorIncrease shouldBe DEFAULT_INCREASE
            defaults.mostFailures shouldBe 2
            defaults.interval shouldBe 1.minutes
            defaults.mostInconclusive shouldBe DEFAULT_INCONCLUSIVE
            defaults.percentile shouldBe DEFAULT_PERCENTILE
        }

        test("takes the interval and the limit of inconclusive intervals the analysis names") {
            val named = analysis.copy(intervalSeconds = PAUSE_SECONDS / 2, inconclusiveLimit = 1)
            named.interval shouldBe 30.seconds
            named.mostInconclusive shouldBe 1
        }
    }

    context("the next status of a rollout") {
        test("starts at the weight of the first step and keeps it while it holds") {
            val start = startOf(rollout)
            start.weight shouldBe TENTH
            val held = nextOf(rollout, Verdict.Advance, Duration.ZERO)
            held.step shouldBe start.step
            held.weight shouldBe start.weight
            isProgressing(rollout) shouldBe true
        }

        test("moves to the next step once the pause passed, and is promoted after the last") {
            nextOf(rollout, Verdict.Advance, 30.seconds).step shouldBe 0
            val second = nextOf(rollout, Verdict.Advance, 1.minutes)
            second.step shouldBe 1
            second.weight shouldBe HALF
            val promoted = nextOf(rollout.copy(status = second), Verdict.Advance, Duration.ZERO)
            promoted.phase shouldBe ControlPlaneRolloutPhase.PROMOTED
            promoted.weight shouldBe ALL
            isProgressing(rollout.copy(status = promoted)) shouldBe false
        }

        test("counts failures and falls back to the old version at the limit") {
            val once = nextOf(rollout, Verdict.Fail, Duration.ZERO)
            once.failures shouldBe 1
            once.phase shouldBe ControlPlaneRolloutPhase.PROGRESSING
            val twice = nextOf(rollout.copy(status = once), Verdict.Fail, Duration.ZERO)
            twice.phase shouldBe ControlPlaneRolloutPhase.ROLLEDBACK
            twice.weight shouldBe 0
            isProgressing(rollout.copy(status = twice)) shouldBe false
        }

        test("falls back after too many intervals in a row without enough calls") {
            val once = nextOf(rollout, Verdict.Inconclusive, Duration.ZERO)
            once.inconclusive shouldBe 1
            val current = (1 until DEFAULT_INCONCLUSIVE).fold(rollout.copy(status = once)) { last, _ ->
                last.copy(status = nextOf(last, Verdict.Inconclusive, Duration.ZERO))
            }
            current.status?.phase shouldBe ControlPlaneRolloutPhase.ROLLEDBACK
            nextOf(rollout.copy(status = once), Verdict.Advance, Duration.ZERO).inconclusive shouldBe 0
        }

        test("records its analyses, the latest thirty-two") {
            val canary = Totals(requests = MANY, errors = 1, bounds = BOUNDS, latencies = listOf(MANY, 0L, 0L, 0L))
            val verdicts = listOf(
                Verdict.Advance to true,
                Verdict.Advance to false,
                Verdict.Fail to false,
                Verdict.Inconclusive to false,
            )
            val named = verdicts.map { (verdict, isMoved) ->
                resultOf(
                    verdict = verdict,
                    isMoved = isMoved,
                    canary = canary,
                    stable = Totals.NONE,
                    percentile = DEFAULT_PERCENTILE,
                    at = 1L,
                ).verdict
            }
            named shouldBe listOf(
                ControlPlaneRolloutAnalysisResultVerdict.ADVANCED,
                ControlPlaneRolloutAnalysisResultVerdict.HELD,
                ControlPlaneRolloutAnalysisResultVerdict.FAILED,
                ControlPlaneRolloutAnalysisResultVerdict.INCONCLUSIVE,
            )
            val result = resultOf(
                verdict = Verdict.Advance,
                isMoved = false,
                canary = canary,
                stable = Totals.NONE,
                percentile = DEFAULT_PERCENTILE,
                at = 1L,
            )
            result.stableLatency shouldBe null
            val status = (0..KEPT).fold(startOf(rollout)) { last, _ -> recorded(last, result) }
            status.analyses?.size shouldBe KEPT
        }

        test("holds a step beyond the last one as if it were the last one") {
            val short = rollout.copy(steps = rollout.steps.take(1))
            val beyond = short.copy(status = startOf(short).copy(step = short.steps.size + 1))
            nextOf(beyond, Verdict.Advance, 30.seconds).phase shouldBe ControlPlaneRolloutPhase.PROGRESSING
            nextOf(beyond, Verdict.Advance, 1.minutes).phase shouldBe ControlPlaneRolloutPhase.PROMOTED
            startOf(rollout.copy(steps = emptyList())).weight shouldBe 0
        }

        test("works without an analysis and without pauses") {
            val bare = rollout.copy(analysis = null, steps = listOf(ControlPlaneRolloutStep(weight = TENTH)))
            nextOf(bare, Verdict.Advance, Duration.ZERO).phase shouldBe ControlPlaneRolloutPhase.PROMOTED
        }
    }

    context("the totals of the calls") {
        test("add up and give a share of errors, none for no calls") {
            totalOf(List(2) { Totals(requests = 2, errors = 1) }).rate shouldBe HALF_RATE
            Totals.NONE.rate shouldBe 0.0
        }

        test("add up their latencies under the bounds most instances share and interpolate within a bucket") {
            val first = Totals(requests = 2, errors = 0, bounds = BOUNDS, latencies = listOf(1L, 1L, 0L, 0L))
            val summed = totalOf(listOf(Totals.NONE, first, first))
            summed.latencies shouldBe listOf(2L, 2L, 0L, 0L)
            val odd = Totals(requests = 1, errors = 1, bounds = listOf(1.0), latencies = listOf(1L, 0L))
            val mixed = totalOf(listOf(odd, first, first, odd, first))
            mixed.latencies shouldBe totalOf(listOf(first, first, first)).latencies
            mixed.requests shouldBe summed.requests + summed.requests
            mixed.errors shouldBe 2L
            totalOf(emptyList()).latencies shouldBe emptyList()
            summed.latencyAt(HALF_RATE) shouldBe BOUNDS.first()
            Totals(
                requests = 1,
                errors = 0,
                bounds = BOUNDS,
                latencies = listOf(0L, 0L, 0L, 1L),
            ).latencyAt(HALF_RATE) shouldBe
                BOUNDS.last()
            Totals.NONE.latencyAt(HALF_RATE) shouldBe null
        }

        test("stay at the largest number instead of overflowing, and leave out latencies that miss a bucket") {
            val most = Totals(requests = Long.MAX_VALUE, errors = 0, bounds = BOUNDS, latencies = listOf(1L))
            val sum = totalOf(listOf(most, Totals(requests = 1, errors = 1)))
            sum.requests shouldBe Long.MAX_VALUE
            sum.errors shouldBe 1L
            sum.latencies shouldBe emptyList()
        }
    }

    context("the statistics") {
        test("find the quantiles of the standard normal distribution in its centre and its tail") {
            quantileOfNormal(HALF_RATE) shouldBe (0.0 plusOrMinus TOLERANCE)
            quantileOfNormal(NINETY_FIVE) shouldBe (Z_95 plusOrMinus TOLERANCE)
            quantileOfNormal(DEFAULT_PERCENTILE) shouldBe (Z_99 plusOrMinus TOLERANCE)
            quantileOfNormal(NEARLY_ALL) shouldBe (Z_9999 plusOrMinus TOLERANCE)
            isWorseBeyondChance(Totals.NONE, Totals.NONE, confidence = DEFAULT_PERCENTILE) shouldBe false
        }
    }

    context("the analysis of a rollout") {
        test("reads every threshold it names and takes the defaults for the rest") {
            val strict = ControlPlaneRolloutAnalysis(
                minRequests = MANY,
                objective = STRICT_OBJECTIVE,
                confidence = NINETY_FIVE,
                latencyPercentile = HALF_RATE,
                maxLatencyIncrease = 0.0,
            )
            val fast = Totals(requests = MANY, errors = 0, bounds = BOUNDS, latencies = listOf(MANY, 0L, 0L, 0L))
            val slower = Totals(requests = MANY, errors = 0, bounds = BOUNDS, latencies = listOf(0L, MANY, 0L, 0L))
            verdictOf(canary = slower, stable = fast, analysis = strict) shouldBe Verdict.Fail
            verdictOf(canary = fast, stable = fast, analysis = ControlPlaneRolloutAnalysis()) shouldBe Verdict.Advance
            val unmeasured = Totals(requests = MANY, errors = 0)
            verdictOf(canary = unmeasured, stable = fast, analysis = strict) shouldBe Verdict.Advance
        }
    }

    context("the actions on a rollout") {
        test("pause, resume, abort and promote only from the phases they apply to") {
            checkNotNull(pausedOf(rollout)).status?.phase shouldBe ControlPlaneRolloutPhase.PAUSED
            resumedOf(rollout) shouldBe null
            isJudged(rollout) shouldBe true
            val paused = checkNotNull(pausedOf(rollout))
            isJudged(paused) shouldBe false
            isEnded(paused) shouldBe false
            checkNotNull(resumedOf(paused)).status?.phase shouldBe ControlPlaneRolloutPhase.PROGRESSING
            checkNotNull(abortedOf(rollout)).status?.weight shouldBe 0
            checkNotNull(promotedOf(rollout)).status?.weight shouldBe ALL
            checkNotNull(abortedOf(paused)).status?.phase shouldBe ControlPlaneRolloutPhase.ROLLEDBACK
            val promoted = checkNotNull(promotedOf(paused))
            promoted.status?.weight shouldBe ALL
            isEnded(promoted) shouldBe true
            pausedOf(promoted) shouldBe null
            abortedOf(promoted) shouldBe null
            promotedOf(promoted) shouldBe null
        }
    }

    context("a rollout that is written again") {
        test("keeps its status within its new steps for the same release and starts anew for another one") {
            val status = startOf(rollout).copy(step = 1, weight = HALF)
            val stored = rollout.copy(status = status)
            governedOf(rollout, stored).getOrNull()?.status shouldBe status
            val short = rollout.copy(steps = rollout.steps.take(1))
            governedOf(short, stored).getOrNull()?.status shouldBe status.copy(step = 0, weight = TENTH)
            governedOf(rollout.copy(steps = emptyList()), stored).getOrNull()?.status shouldBe status.copy(step = 0)
            governedOf(body = rollout, stored = rollout).getOrNull()?.status shouldBe startOf(rollout)
            val next = rollout.copy(canary = "3.0.0")
            governedOf(body = next, stored = stored) shouldBe Outcome.Failure(ControlPlaneFailure.Conflict)
            governedOf(rollout.copy(service = "payments"), stored) shouldBe
                Outcome.Failure(ControlPlaneFailure.Conflict)
            val ended = checkNotNull(promotedOf(stored))
            governedOf(body = next, stored = ended).getOrNull()?.status shouldBe startOf(next)
            governedOf(body = short, stored = ended).getOrNull()?.status shouldBe ended.status
        }

        test("clashes only with another one that runs for the same service") {
            val ended = checkNotNull(abortedOf(rollout))
            val foreign = rollout.copy(service = "payments")
            isClashing(rollout = rollout, other = rollout) shouldBe true
            isClashing(rollout, foreign) shouldBe false
            isClashing(rollout, ended) shouldBe false
            isClashing(rollout = ended, other = rollout) shouldBe false
            runningOf(listOf(foreign, ended), rollout.service) shouldBe null
            runningOf(listOf(foreign, ended, rollout), rollout.service) shouldBe rollout
        }
    }

    context("the change of the signals of an instance") {
        test("is what grew since the interval began, all of it after a restart, and none without signals") {
            deltaOf(current = null, before = null) shouldBe Totals.NONE
            val before = ControlPlaneSignals(
                requests = MANY,
                errors = 1,
                latencyBounds = BOUNDS,
                latencyCounts = listOf(MANY, 0L, 0L, 0L),
            )
            val after = ControlPlaneSignals(
                requests = 2 * MANY,
                errors = 2,
                latencyBounds = BOUNDS,
                latencyCounts = listOf(MANY, MANY, 0L, 0L),
            )
            val grown = deltaOf(current = after, before = before)
            grown.requests shouldBe MANY
            grown.latencies shouldBe listOf(0L, MANY, 0L, 0L)
            val restarted = deltaOf(current = before, before = after)
            restarted.requests shouldBe MANY
            restarted.latencies shouldBe listOf(MANY, 0L, 0L, 0L)
            val rebounded = deltaOf(current = after, before = before.copy(latencyBounds = listOf(1.0)))
            rebounded.latencies shouldBe after.latencyCounts
            deltaOf(current = before, before = before.copy(errors = 2)).requests shouldBe MANY
            val resized = deltaOf(current = after, before = before.copy(latencyCounts = listOf(MANY)))
            resized.latencies shouldBe after.latencyCounts
            deltaOf(
                current = ControlPlaneSignals(requests = 1, errors = 0),
                before = null,
            ).latencies shouldBe emptyList()
            Totals(requests = 1, errors = 0, bounds = BOUNDS, latencies = listOf(1L)).latencyAt(HALF_RATE) shouldBe null
            Totals(requests = 1, errors = 0, latencies = listOf(1L)).latencyAt(HALF_RATE) shouldBe null
        }
    }
})
