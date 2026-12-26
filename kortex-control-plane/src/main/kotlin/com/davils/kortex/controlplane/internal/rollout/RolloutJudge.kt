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
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.controlplane.ControlPlaneEvent
import com.davils.kortex.controlplane.ControlPlaneFailure
import com.davils.kortex.controlplane.internal.cache.Cache
import com.davils.kortex.controlplane.internal.controller.Faults
import com.davils.kortex.controlplane.internal.registry.Fence
import com.davils.kortex.controlplane.internal.registry.Resources
import com.davils.kortex.network.api.controlplane.model.ControlPlaneInstance
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRollout
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRolloutAnalysis
import com.davils.kortex.network.api.controlplane.model.ControlPlaneSignals
import kotlin.time.Clock
import kotlin.time.ComparableTimeMark
import kotlin.time.TimeSource

internal class RolloutJudge(
    private val rollouts: Resources<ControlPlaneRollout>,
    private val rolloutCache: Cache<ControlPlaneRollout>,
    private val instanceCache: Cache<ControlPlaneInstance>,
    private val signals: SignalStore,
    private val clock: Clock,
    private val report: (ControlPlaneEvent) -> Unit = {},
    private val faults: Faults = Faults(report),
    private val timeSource: TimeSource.WithComparableMarks = TimeSource.Monotonic,
) {
    private val windows: MutableMap<Release, Window> = mutableMapOf()

    fun begin() {
        windows.clear()
    }

    suspend fun tick(fence: Fence) {
        val active = rolloutCache.snapshot.items.values
            .filter(::isProgressing)
        windows.keys.retainAll(active.map(::releaseOf).toSet())
        val read = signals.samples()
        val isRead = faults.contained(work = WORK) { check(read is Outcome.Success) { UNREAD } }
        val sampled = read.getOrNull()?.takeIf { isRead } ?: return
        val now = timeSource.markNow()
        active.forEach { rollout ->
            faults.contained(work = WORK, subject = rollout.metadata.name) {
                judged(cached = rollout, sampled = sampled, now = now, fence = fence)
            }
        }
    }

    private suspend fun judged(
        cached: ControlPlaneRollout,
        sampled: Map<String, Sample>,
        now: ComparableTimeMark,
        fence: Fence,
    ) {
        val release = releaseOf(cached)
        val since = cached.metadata.resourceVersion ?: 0L
        val opened = windows[release] ?: Window(since = since, startedAt = now, stepStartedAt = now)
        val window = opened.seen(sampled)
        windows[release] = window
        val isDue = now - window.startedAt >= analysisOf(cached).interval
        val stored = rollouts.get(release.name)
        val fresh = stored.getOrNull()?.resource
        val isUnchanged = fresh != null && releaseOf(fresh) == release
        val rollout = fresh?.takeIf { found -> isDue && isUnchanged && isJudged(found) } ?: return
        val analysis = analysisOf(rollout)
        val canary = totalsOf(rollout = rollout, sampled = sampled, baseline = window.baseline, isCanary = true)
        val stable = totalsOf(rollout = rollout, sampled = sampled, baseline = window.baseline, isCanary = false)
        val current = rollout.status ?: startOf(rollout)
        val verdict = verdictOf(canary, stable, analysis)
        val next = nextOf(rollout, verdict, now - window.stepStartedAt)
        val isMoved = next.step != current.step
        val result = resultOf(
            verdict = verdict,
            isMoved = isMoved,
            canary = canary,
            stable = stable,
            percentile = analysis.percentile,
            at = clock.now().toEpochMilliseconds(),
        )
        windows[release] = window.next(now = now, isMoved = isMoved).seen(sampled)
        val written = rollouts.put(rollout.copy(status = recorded(next, result)), fence = fence)
        check(written.failureOrNull() != ControlPlaneFailure.Invalid) { "The registry refuses the status of a rollout" }
        val isMovedOn = written is Outcome.Success && next.phase != current.phase
        if (isMovedOn) report(ControlPlaneEvent.RolloutTransitioned(rollout = release.name, phase = next.phase))
    }

    private fun releaseOf(rollout: ControlPlaneRollout): Release =
        Release(name = rollout.metadata.name, service = rollout.service, canary = rollout.canary)

    private fun analysisOf(rollout: ControlPlaneRollout): ControlPlaneRolloutAnalysis =
        rollout.analysis ?: ControlPlaneRolloutAnalysis()

    private fun totalsOf(
        rollout: ControlPlaneRollout,
        sampled: Map<String, Sample>,
        baseline: Map<String, ControlPlaneSignals>,
        isCanary: Boolean,
    ): Totals {
        val members = instanceCache.snapshot.items.values.filter { instance ->
            val isOfCanary = instance.spec.version == rollout.canary
            instance.spec.service == rollout.service && isOfCanary == isCanary
        }
        val parts = members.map { instance ->
            val name = instance.metadata.name
            deltaOf(current = sampled[name]?.signals, before = baseline[name])
        }
        return totalOf(parts)
    }

    private data class Release(val name: String, val service: String, val canary: String)

    companion object {
        private const val UNREAD: String = "The signals of the instances could not be read"
        const val WORK: String = "rollouts"
    }
}
