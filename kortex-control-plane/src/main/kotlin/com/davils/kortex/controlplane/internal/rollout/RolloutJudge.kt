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
import com.davils.kortex.controlplane.ControlPlaneEvent
import com.davils.kortex.controlplane.internal.cache.Cache
import com.davils.kortex.controlplane.internal.registry.Fence
import com.davils.kortex.controlplane.internal.registry.Resources
import com.davils.kortex.network.api.controlplane.model.ControlPlaneInstance
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRollout
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRolloutAnalysis
import com.davils.kortex.network.api.controlplane.model.ControlPlaneSignals
import kotlin.time.Clock
import kotlin.time.Instant

internal class RolloutJudge(
    private val rollouts: Resources<ControlPlaneRollout>,
    private val rolloutCache: Cache<ControlPlaneRollout>,
    private val instanceCache: Cache<ControlPlaneInstance>,
    private val signals: SignalStore,
    private val clock: Clock,
    private val report: (ControlPlaneEvent) -> Unit = {},
) {
    private val windows: MutableMap<String, Window> = mutableMapOf()

    suspend fun tick(fence: Fence) {
        val active = rolloutCache.snapshot.items.values
            .filter(::isProgressing)
        windows.keys.retainAll(active.map { rollout -> rollout.metadata.name }.toSet())
        val sampled = signals.all().getOrNull() ?: return
        val now = clock.now()
        active.forEach { rollout -> judged(cached = rollout, sampled = sampled, now = now, fence = fence) }
    }

    private suspend fun judged(
        cached: ControlPlaneRollout,
        sampled: Map<String, ControlPlaneSignals>,
        now: Instant,
        fence: Fence,
    ) {
        val name = cached.metadata.name
        val window = windows.getOrPut(name) { Window(startedAt = now, baseline = sampled, stepStartedAt = now) }
        val isDue = now - window.startedAt >= analysisOf(cached).interval
        val stored = rollouts.get(name)
        val fresh = stored.getOrNull()?.resource
        val rollout = fresh?.takeIf { found -> isDue && isJudged(found) } ?: return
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
            at = now.toEpochMilliseconds(),
        )
        val stepStartedAt = window.stepStartedAt.takeUnless { isMoved } ?: now
        windows[name] = Window(startedAt = now, baseline = sampled, stepStartedAt = stepStartedAt)
        val written = rollouts.put(rollout.copy(status = recorded(next, result)), fence = fence)
        val isMovedOn = written is Outcome.Success && next.phase != current.phase
        if (isMovedOn) report(ControlPlaneEvent.RolloutTransitioned(rollout = name, phase = next.phase))
    }

    private fun analysisOf(rollout: ControlPlaneRollout): ControlPlaneRolloutAnalysis =
        rollout.analysis ?: ControlPlaneRolloutAnalysis()

    private fun totalsOf(
        rollout: ControlPlaneRollout,
        sampled: Map<String, ControlPlaneSignals>,
        baseline: Map<String, ControlPlaneSignals>,
        isCanary: Boolean,
    ): Totals {
        val members = instanceCache.snapshot.items.values.filter { instance ->
            val isOfCanary = instance.spec.version == rollout.canary
            instance.spec.service == rollout.service && isOfCanary == isCanary
        }
        return members.fold(Totals.NONE) { sum, instance ->
            val name = instance.metadata.name
            sum + deltaOf(current = sampled[name], before = baseline[name])
        }
    }

    private class Window(
        val startedAt: Instant,
        val baseline: Map<String, ControlPlaneSignals>,
        val stepStartedAt: Instant,
    )
}
