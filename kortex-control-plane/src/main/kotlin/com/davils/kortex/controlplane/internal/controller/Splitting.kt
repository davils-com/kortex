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

import com.davils.kortex.controlplane.internal.cache.Cache
import com.davils.kortex.controlplane.internal.rollout.isProgressing
import com.davils.kortex.controlplane.internal.rollout.runningOf
import com.davils.kortex.controlplane.internal.rollout.startOf
import com.davils.kortex.network.api.controlplane.model.ControlPlaneEndpointSlice
import com.davils.kortex.network.api.controlplane.model.ControlPlaneInstance
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRollout
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRolloutPhase
import com.davils.kortex.network.api.controlplane.model.ControlPlaneSplit

internal class Splitting(rollouts: Cache<ControlPlaneRollout>?) {
    private val isKnown: Boolean = rollouts?.isSynced ?: true
    private val known: Collection<ControlPlaneRollout> = rollouts?.run { snapshot.items.values }.orEmpty()
    private val byService: Map<String, List<ControlPlaneRollout>> = known.groupBy { rollout -> rollout.service }

    fun splitOf(
        service: String,
        members: List<ControlPlaneInstance>,
        existing: List<ControlPlaneEndpointSlice>,
    ): ControlPlaneSplit? {
        if (!isKnown) return existing.firstNotNullOfOrNull { slice -> slice.split }
        val rollouts = byService[service].orEmpty().sortedByDescending(::revisionOf)
        val ruling = runningOf(rollouts, service) ?: rollouts.firstOrNull()
        val served = members.mapNotNull { instance -> instance.spec.version } +
            existing.flatMap { slice -> slice.endpoints.mapNotNull { endpoint -> endpoint.version } }
        return ruling?.let { rollout -> splitOf(rollout, excludedOf(rollouts, rollout, served.toSet())) }
    }

    private fun excludedOf(
        newestFirst: List<ControlPlaneRollout>,
        ruling: ControlPlaneRollout,
        served: Set<String>,
    ): List<String> {
        val latest = newestFirst.distinctBy { rollout -> rollout.canary }
        val failed = latest.filter { rollout -> rollout.status?.phase == ControlPlaneRolloutPhase.ROLLEDBACK }
        val versions = failed.map { rollout -> rollout.canary }
        val excluded = versions.filter { version -> version != ruling.canary && version in served }
        return excluded.take(MAX_EXCLUDED).sorted()
    }

    private fun splitOf(rollout: ControlPlaneRollout, excluded: List<String>): ControlPlaneSplit {
        val status = rollout.status ?: startOf(rollout)
        val step = rollout.steps.getOrNull(status.step)
        return ControlPlaneSplit(
            canary = rollout.canary,
            weight = status.weight,
            zones = step?.zones?.takeIf { isProgressing(rollout) },
            splitBy = rollout.splitBy,
            seed = rollout.metadata.name,
            excluded = excluded.ifEmpty { null },
        )
    }

    private fun revisionOf(rollout: ControlPlaneRollout): Long = rollout.metadata.resourceVersion ?: 0L

    private companion object {
        private const val MAX_EXCLUDED: Int = 32
    }
}
