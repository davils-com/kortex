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

import com.davils.kollect.core.MeterRegistry
import com.davils.kortex.controlplane.internal.cache.Cache
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRollout

private const val ROLLOUT: String = "rollout"

internal fun MeterRegistry.observeRollouts(rollouts: Cache<ControlPlaneRollout>) {
    observedGauge(name = "kortex.controlplane.rollout.weight", configure = {
        description = "The share of the calls in basis points that the canary of each progressing rollout takes."
        labelKeys(ROLLOUT)
    }) {
        val progressing = rollouts.snapshot.items.values
            .filter(::isProgressing)
        progressing.forEach { rollout ->
            val weight = rollout.status?.weight ?: 0
            observe(weight.toDouble(), rollout.metadata.name)
        }
    }
}
