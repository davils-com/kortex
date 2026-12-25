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

@file:OptIn(ExperimentalAtomicApi::class, DavilsInternal::class)

package com.davils.kortex.agent.internal

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.core.flags.FlagRule
import com.davils.kortex.core.flags.bucketOf
import com.davils.kortex.core.tuning.RemotePatch
import com.davils.kortex.core.tuning.TuningSource
import com.davils.kortex.network.api.controlplane.model.ControlPlaneAcknowledgement
import com.davils.kortex.network.api.controlplane.model.ControlPlaneConfig
import com.davils.kortex.network.api.controlplane.model.ControlPlaneStagingStatusPhase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.update

private const val MAX_ACKNOWLEDGEMENTS: Int = 64
private const val STABLE: Long = 0L

internal class ConfigTuning(private val service: String, private val instance: String = "") : TuningSource {
    private val configs: MutableStateFlow<Map<String, ControlPlaneConfig>> = MutableStateFlow(emptyMap())
    private val acknowledged: AtomicReference<Map<String, ControlPlaneAcknowledgement>> = AtomicReference(emptyMap())

    fun update(known: Map<String, ControlPlaneConfig>) {
        configs.value = known
    }

    fun acknowledgements(): List<ControlPlaneAcknowledgement> = acknowledged.load().values.toList()

    override fun patchesOf(section: String): Flow<RemotePatch?> {
        val patches = configs.map { known -> patchOf(known.values, section) }
        return patches.distinctUntilChanged()
    }

    override fun acknowledge(section: String, patch: RemotePatch, isApplied: Boolean) {
        if (patch.revision == STABLE) return
        val acknowledgement = ControlPlaneAcknowledgement(
            config = patch.source,
            generation = patch.revision,
            applied = isApplied,
        )
        acknowledged.update { current ->
            val others = current.values.filter { found -> found.config != patch.source }
            val kept = others.takeLast(MAX_ACKNOWLEDGEMENTS - 1) + acknowledgement
            kept.associateBy { found -> found.config }
        }
    }

    private fun patchOf(known: Collection<ControlPlaneConfig>, section: String): RemotePatch? {
        val mine = known.filter { config -> config.service == service && config.section == section }
        val chosen = mine.minByOrNull { config -> config.metadata.name } ?: return null
        val revision = chosen.status?.generation ?: chosen.metadata.resourceVersion ?: STABLE
        val patch = patchFor(chosen, instance)
        return patch?.let { found ->
            RemotePatch(
                patch = JsonObject(found),
                source = chosen.metadata.name,
                revision = revision.takeIf { isTaken(chosen, instance) } ?: STABLE,
            )
        }
    }
}

internal fun patchFor(config: ControlPlaneConfig, instance: String): Map<String, JsonElement>? =
    config.patch.takeIf { isTaken(config, instance) } ?: config.status?.stable

private fun isTaken(config: ControlPlaneConfig, instance: String): Boolean {
    val status = config.status ?: return true
    val share = status.basisPoints ?: FlagRule.FULL
    val isCovered = status.canary == instance || bucketOf(salt = config.metadata.name, key = instance) < share
    val isPromoted = status.phase == ControlPlaneStagingStatusPhase.PROMOTED
    val isTried = status.phase == ControlPlaneStagingStatusPhase.PROGRESSING && isCovered
    return isPromoted || isTried
}
