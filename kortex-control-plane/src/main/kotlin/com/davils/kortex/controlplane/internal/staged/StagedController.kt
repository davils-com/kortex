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

import com.davils.kore.core.failure.attempted
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.controlplane.ControlPlaneEvent
import com.davils.kortex.controlplane.internal.api.Parts
import com.davils.kortex.controlplane.internal.registry.Fence
import com.davils.kortex.network.api.controlplane.model.ControlPlaneConfig
import com.davils.kortex.network.api.controlplane.model.ControlPlaneSignals
import kotlin.time.Clock

internal class StagedController(private val parts: Parts, private val clock: Clock) {
    suspend fun tick(fence: Fence) {
        val cached = parts.configCache.snapshot.items.values
        val staged = cached.filter(::isProgressing)
        if (staged.isNotEmpty()) judgedAll(staged, fence)
    }

    private suspend fun judgedAll(staged: List<ControlPlaneConfig>, fence: Fence) {
        val listing = parts.signals.all()
        val sampled = listing.getOrNull() ?: return
        staged.forEach { config -> attempted { judged(config.metadata.name, sampled, fence) } }
    }

    private suspend fun judged(name: String, sampled: Map<String, ControlPlaneSignals>, fence: Fence) {
        val held = parts.configs.get(name)
        val fresh = held.getOrNull()?.resource ?: return
        val now = clock.now().toEpochMilliseconds()
        val next = nextOf(config = fresh, ready = readyOf(fresh), acknowledged = sampled, now = now)
        val status = next ?: return
        val written = parts.configs.put(resource = fresh.copy(status = status), fence = fence)
        val isMovedOn = written is Outcome.Success && status.phase != fresh.status?.phase
        if (isMovedOn) parts.report(ControlPlaneEvent.StagingTransitioned(config = name, phase = status.phase))
    }

    private fun readyOf(config: ControlPlaneConfig): List<String> {
        val instances = parts.instanceCache.snapshot.items.values
        val mine = instances.filter { instance -> instance.spec.service == config.service && instance.status.ready }
        return mine.map { instance -> instance.metadata.name }.sorted()
    }
}
