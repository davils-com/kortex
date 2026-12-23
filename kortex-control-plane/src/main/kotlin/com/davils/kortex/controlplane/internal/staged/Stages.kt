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

@file:OptIn(DavilsInternal::class)

package com.davils.kortex.controlplane.internal.staged

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.core.flags.FlagRule
import com.davils.kortex.core.flags.bucketOf
import com.davils.kortex.network.api.controlplane.model.ControlPlaneConfig
import com.davils.kortex.network.api.controlplane.model.ControlPlaneSignals
import com.davils.kortex.network.api.controlplane.model.ControlPlaneStaging
import com.davils.kortex.network.api.controlplane.model.ControlPlaneStagingStatus
import com.davils.kortex.network.api.controlplane.model.ControlPlaneStagingStatusPhase
import kotlinx.serialization.json.JsonElement

private const val DEFAULT_INTERVAL_SECONDS: Int = 60
private const val MILLIS: Long = 1_000L

internal fun isProgressing(config: ControlPlaneConfig): Boolean =
    config.status?.phase == ControlPlaneStagingStatusPhase.PROGRESSING

internal fun effectiveOf(config: ControlPlaneConfig): Map<String, JsonElement>? {
    val status = config.status ?: return config.patch
    return config.patch.takeIf { status.phase == ControlPlaneStagingStatusPhase.PROMOTED } ?: status.stable
}

internal fun stagedOf(body: ControlPlaneConfig, stored: ControlPlaneConfig?): ControlPlaneConfig {
    val stable = stored?.let(::effectiveOf)
    val generation = (stored?.status?.generation ?: 0L) + 1L
    val started = ControlPlaneStagingStatus(
        phase = ControlPlaneStagingStatusPhase.PROGRESSING,
        generation = generation,
        step = 0,
        basisPoints = 0,
        stable = stable,
    )
    return body.copy(status = started.takeIf { body.staged != null })
}

internal fun isCovered(config: ControlPlaneConfig, instance: String): Boolean {
    val status = config.status
    val isCanary = status?.canary == instance
    val share = status?.basisPoints ?: FlagRule.FULL
    return isCanary || bucketOf(salt = config.metadata.name, key = instance) < share
}

internal fun nextOf(
    config: ControlPlaneConfig,
    ready: List<String>,
    acknowledged: Map<String, ControlPlaneSignals>,
    now: Long,
): ControlPlaneStagingStatus? {
    val status = config.status?.takeIf { isProgressing(config) } ?: return null
    val heard = heardOf(config = config, generation = status.generation, ready = ready, acknowledged = acknowledged)
    val isRefused = heard.containsValue(false)
    val refused = status.copy(phase = ControlPlaneStagingStatusPhase.ROLLED_BACK, since = now).takeIf { isRefused }
    return refused ?: pickedOf(status, ready, now) ?: advancedOf(
        config = config,
        status = status,
        ready = ready,
        heard = heard,
        now = now,
    )
}

private fun heardOf(
    config: ControlPlaneConfig,
    generation: Long,
    ready: List<String>,
    acknowledged: Map<String, ControlPlaneSignals>,
): Map<String, Boolean> {
    val name = config.metadata.name
    val heard = ready.mapNotNull { instance ->
        val acknowledgements = acknowledged[instance]?.applied.orEmpty()
        val mine = acknowledgements.firstOrNull { found -> found.config == name && found.generation == generation }
        mine?.let { found -> instance to found.applied }
    }
    return heard.toMap()
}

private fun pickedOf(status: ControlPlaneStagingStatus, ready: List<String>, now: Long): ControlPlaneStagingStatus? {
    val picked = ready.minOrNull().takeIf { status.canary == null }
    return picked?.let { canary -> status.copy(canary = canary, since = now) }
}

private fun advancedOf(
    config: ControlPlaneConfig,
    status: ControlPlaneStagingStatus,
    ready: List<String>,
    heard: Map<String, Boolean>,
    now: Long,
): ControlPlaneStagingStatus? {
    val staging = config.staged ?: ControlPlaneStaging(steps = emptyList())
    val interval = (staging.intervalSeconds ?: DEFAULT_INTERVAL_SECONDS) * MILLIS
    val isDue = now - (status.since ?: now) >= interval
    val isApplied = ready.filter { instance -> isCovered(config, instance) }.all { instance -> heard[instance] == true }
    val steps = staging.steps
    val isLast = status.step >= steps.size
    val promoted = status.copy(
        phase = ControlPlaneStagingStatusPhase.PROMOTED,
        basisPoints = FlagRule.FULL,
        since = now,
    )
    val next = promoted.takeIf { isLast } ?: status.copy(
        step = status.step + 1,
        basisPoints = steps.getOrNull(status.step),
        since = now,
    )
    return next.takeIf { isDue && isApplied }
}
