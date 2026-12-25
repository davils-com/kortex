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

@file:OptIn(ExperimentalAtomicApi::class)

package com.davils.kortex.controlplane.internal.api

import com.davils.kortex.controlplane.ControlPlaneEvent
import com.davils.kortex.network.api.controlplane.model.ControlPlaneConfig
import com.davils.kortex.network.api.controlplane.model.ControlPlaneInstance
import com.davils.kortex.network.api.controlplane.model.ControlPlaneSignals
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.fetchAndUpdate

internal class ConfigRefusals(private val report: (ControlPlaneEvent) -> Unit) {
    private val told: AtomicReference<Map<String, Long>> = AtomicReference(emptyMap())

    fun heard(configs: Map<String, ControlPlaneConfig>, instance: ControlPlaneInstance, signals: ControlPlaneSignals) {
        val service = instance.spec.service
        val refused = signals.applied.orEmpty().filterNot { acknowledgement -> acknowledgement.applied }
        refused.forEach { acknowledgement ->
            val name = acknowledgement.config
            val config = configs[name]?.takeIf { found -> found.service == service }
            val generation = config?.let(::generationOf)
            val isNew = generation == acknowledgement.generation && isUntold(name, generation, configs)
            val event =
                ControlPlaneEvent.ConfigRefused(config = name, service = service, instance = instance.metadata.name)
            if (isNew) report(event)
        }
    }

    private fun isUntold(name: String, generation: Long, configs: Map<String, ControlPlaneConfig>): Boolean {
        val before = told.fetchAndUpdate { known ->
            known.filterKeys { kept -> kept in configs } + (name to generation)
        }
        return before[name] != generation
    }

    private fun generationOf(config: ControlPlaneConfig): Long? =
        config.status?.generation ?: config.metadata.resourceVersion
}
