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

import com.davils.kortex.network.api.controlplane.model.ControlPlaneRollout
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRolloutAnalysis
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRolloutAnalysisResult
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRolloutAnalysisResultVerdict
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRolloutPhase
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRolloutStatus
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

internal const val ALL: Int = 10_000

private const val LEAST_REQUESTS: Long = 100L
private const val MOST_ERROR_INCREASE: Double = 0.005
private const val MOST_FAILURES: Int = 2
private const val MOST_INCONCLUSIVE: Int = 5
private const val INTERVAL_SECONDS: Int = 60
private const val OBJECTIVE: Double = 0.999
private const val CONFIDENCE: Double = 0.99
private const val PERCENTILE: Double = 0.99
private const val MOST_LATENCY_INCREASE: Double = 0.2
private const val FAST_BURN: Double = 14.4
private const val MOST_ANALYSES: Int = 32

internal val ControlPlaneRolloutAnalysis.leastRequests: Long get() = minRequests ?: LEAST_REQUESTS

internal val ControlPlaneRolloutAnalysis.mostErrorIncrease: Double get() = maxErrorIncrease ?: MOST_ERROR_INCREASE

internal val ControlPlaneRolloutAnalysis.mostFailures: Int get() = failureLimit ?: MOST_FAILURES

internal val ControlPlaneRolloutAnalysis.mostInconclusive: Int get() = inconclusiveLimit ?: MOST_INCONCLUSIVE

internal val ControlPlaneRolloutAnalysis.interval: Duration get() = (intervalSeconds ?: INTERVAL_SECONDS).seconds

internal val ControlPlaneRolloutAnalysis.percentile: Double get() = latencyPercentile ?: PERCENTILE

internal fun verdictOf(canary: Totals, stable: Totals, analysis: ControlPlaneRolloutAnalysis): Verdict {
    if (canary.requests < analysis.leastRequests) return Verdict.Inconclusive
    val allowed = 1.0 - (analysis.objective ?: OBJECTIVE)
    val isBurning = canary.rate / allowed > FAST_BURN
    val isHigher = canary.rate - stable.rate > analysis.mostErrorIncrease
    val isSignificant = isWorseBeyondChance(canary, stable, analysis.confidence ?: CONFIDENCE)
    val canaryLatency = canary.latencyAt(analysis.percentile)
    val stableLatency = stable.latencyAt(analysis.percentile)
    val ceiling = stableLatency?.let { found -> found * (1.0 + (analysis.maxLatencyIncrease ?: MOST_LATENCY_INCREASE)) }
    val isSlower = canaryLatency != null && ceiling != null && canaryLatency > ceiling
    val isProved = isHigher && isSignificant
    val isFailed = isBurning || isProved || isSlower
    return Verdict.Fail.takeIf { isFailed } ?: Verdict.Advance
}

internal fun nextOf(rollout: ControlPlaneRollout, verdict: Verdict, held: Duration): ControlPlaneRolloutStatus {
    val status = rollout.status ?: startOf(rollout)
    val analysis = rollout.analysis ?: ControlPlaneRolloutAnalysis()
    return when (verdict) {
        Verdict.Inconclusive -> inconclusive(status, analysis.mostInconclusive)
        Verdict.Fail -> failed(status, analysis.mostFailures)
        Verdict.Advance -> advanced(rollout, status.copy(failures = 0, inconclusive = 0), held)
    }
}

internal fun recorded(
    status: ControlPlaneRolloutStatus,
    result: ControlPlaneRolloutAnalysisResult,
): ControlPlaneRolloutStatus {
    val kept = status.analyses.orEmpty().takeLast(MOST_ANALYSES - 1) + result
    return status.copy(analyses = kept)
}

internal fun resultOf(
    verdict: Verdict,
    isMoved: Boolean,
    canary: Totals,
    stable: Totals,
    percentile: Double,
    at: Long,
): ControlPlaneRolloutAnalysisResult {
    val held = ControlPlaneRolloutAnalysisResultVerdict.ADVANCED.takeIf { isMoved }
        ?: ControlPlaneRolloutAnalysisResultVerdict.HELD
    val named = when (verdict) {
        Verdict.Inconclusive -> ControlPlaneRolloutAnalysisResultVerdict.INCONCLUSIVE
        Verdict.Fail -> ControlPlaneRolloutAnalysisResultVerdict.FAILED
        Verdict.Advance -> held
    }
    return ControlPlaneRolloutAnalysisResult(
        at = at,
        verdict = named,
        canaryRequests = canary.requests,
        canaryErrors = canary.errors,
        stableRequests = stable.requests,
        stableErrors = stable.errors,
        canaryLatency = canary.latencyAt(percentile),
        stableLatency = stable.latencyAt(percentile),
    )
}

private fun inconclusive(status: ControlPlaneRolloutStatus, limit: Int): ControlPlaneRolloutStatus {
    val count = (status.inconclusive ?: 0) + 1
    val rolledBack = status.copy(phase = ControlPlaneRolloutPhase.ROLLEDBACK, weight = 0, inconclusive = count)
    return rolledBack.takeIf { count >= limit } ?: status.copy(inconclusive = count)
}

private fun failed(status: ControlPlaneRolloutStatus, limit: Int): ControlPlaneRolloutStatus {
    val failures = (status.failures ?: 0) + 1
    val rolledBack = status.copy(phase = ControlPlaneRolloutPhase.ROLLEDBACK, weight = 0, failures = failures)
    return rolledBack.takeIf { failures >= limit } ?: status.copy(failures = failures)
}

private fun advanced(
    rollout: ControlPlaneRollout,
    status: ControlPlaneRolloutStatus,
    held: Duration,
): ControlPlaneRolloutStatus {
    val step = status.step.coerceAtMost(rollout.steps.lastIndex)
    val pause = (rollout.steps.getOrNull(step)?.pauseSeconds ?: 0).seconds
    val next = step + 1
    val promoted = status.copy(phase = ControlPlaneRolloutPhase.PROMOTED, step = rollout.steps.size, weight = ALL)
    val moved = rollout.steps.getOrNull(next)?.let { step -> status.copy(step = next, weight = step.weight) }
    return status.takeIf { held < pause } ?: moved ?: promoted
}
