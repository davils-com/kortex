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

package com.davils.kortex.controlplane.internal.staged

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.controlplane.ControlPlaneEvent
import com.davils.kortex.controlplane.ControlPlaneFailure
import com.davils.kortex.controlplane.internal.api.Parts
import com.davils.kortex.controlplane.internal.controller.Faults
import com.davils.kortex.controlplane.internal.registry.Fence
import com.davils.kortex.network.api.controlplane.model.ControlPlaneConfig
import com.davils.kortex.network.api.controlplane.model.ControlPlaneInstance
import com.davils.kortex.network.api.controlplane.model.ControlPlaneSignals
import com.davils.kortex.network.api.controlplane.model.ControlPlaneStagingStatusPhase
import kotlin.time.Clock
import kotlin.time.TimeSource

internal class StagedController(
    private val parts: Parts,
    private val clock: Clock,
    private val timeSource: TimeSource.WithComparableMarks = TimeSource.Monotonic,
    private val faults: Faults = Faults(parts.report),
) {
    private val watches: MutableMap<String, StageWatch> = mutableMapOf()

    fun begin() {
        watches.clear()
    }

    suspend fun tick(fence: Fence) {
        val isKnown = parts.configCache.isSynced && parts.instanceCache.isSynced
        val cached = parts.configCache.snapshot.items.values
        val staged = cached.filter(::isProgressing)
        watches.keys.retainAll(staged.map { config -> config.metadata.name }.toSet())
        if (isKnown && staged.isNotEmpty()) judgedAll(staged, fence)
    }

    private suspend fun judgedAll(staged: List<ControlPlaneConfig>, fence: Fence) {
        val listing = parts.signals.all()
        val sampled = listing.getOrNull() ?: return
        staged.forEach { config ->
            val name = config.metadata.name
            faults.contained(work = WORK, subject = name) { judged(name, sampled, fence) }
        }
    }

    private suspend fun judged(name: String, sampled: Map<String, ControlPlaneSignals>, fence: Fence) {
        val held = parts.configs.get(name)
        val fresh = held.getOrNull()?.resource ?: return
        val instances = parts.instanceCache.snapshot.items.values
            .filter { instance -> instance.spec.service == fresh.service }
        val watch = watched(fresh, instances)
        val staying = instances.filterNot(::isLeaving)
        val serving = instances.filter(::isServing)
        val view = StageView(
            known = staying.map { instance -> instance.metadata.name }.toSet(),
            ready = serving.map { instance -> instance.metadata.name }.toSet(),
            acknowledged = sampled,
            held = watch.held,
            failing = watch.failing,
            grace = intervalOf(fresh).coerceAtLeast(parts.instanceTtl * GRACE_TTLS),
            at = clock.now().toEpochMilliseconds(),
        )
        val status = nextOf(fresh, view) ?: return
        val next = fresh.copy(status = status)
        val written = parts.configs.put(resource = next, fence = fence)
        check(written.failureOrNull() != ControlPlaneFailure.Invalid) { "The registry refuses the status of a config" }
        if (written is Outcome.Success) moved(to = next, phase = status.phase, instances = instances)
    }

    private fun moved(
        to: ControlPlaneConfig,
        phase: ControlPlaneStagingStatusPhase,
        instances: List<ControlPlaneInstance>,
    ) {
        watched(to, instances)
        if (phase == ControlPlaneStagingStatusPhase.PROGRESSING) return
        parts.report(ControlPlaneEvent.StagingTransitioned(config = to.metadata.name, phase = phase))
    }

    private fun watched(config: ControlPlaneConfig, instances: List<ControlPlaneInstance>): StageWatch {
        val name = config.metadata.name
        val current = watches[name]?.takeIf { watch -> watch.isOf(config) }
        val watch = current ?: StageWatch(status = config.status, timeSource = timeSource)
        watches[name] = watch
        watch.observe(config, instances)
        return watch
    }

    companion object {
        private const val GRACE_TTLS: Int = 2
        const val WORK: String = "configs"
    }
}
