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
import com.davils.kortex.network.api.controlplane.model.ControlPlaneStagingStatus
import com.davils.kortex.network.api.controlplane.model.ControlPlaneStagingStatusPhase
import kotlinx.serialization.json.JsonElement
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val DEFAULT_INTERVAL_SECONDS: Int = 60

internal fun isProgressing(config: ControlPlaneConfig): Boolean =
    config.status?.phase == ControlPlaneStagingStatusPhase.PROGRESSING

internal fun effectiveOf(config: ControlPlaneConfig): Map<String, JsonElement>? {
    val status = config.status ?: return config.patch
    return config.patch.takeIf { status.phase == ControlPlaneStagingStatusPhase.PROMOTED } ?: status.stable
}

internal fun stagedOf(body: ControlPlaneConfig, stored: ControlPlaneConfig?, revision: Long): ControlPlaneConfig {
    val stable = stored?.let(::effectiveOf)
    val generation = revision.coerceAtLeast(stored?.status?.generation ?: 0L) + 1L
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

internal fun intervalOf(config: ControlPlaneConfig): Duration {
    val seconds = config.staged?.intervalSeconds ?: DEFAULT_INTERVAL_SECONDS
    return seconds.seconds
}

internal fun nextOf(config: ControlPlaneConfig, view: StageView): ControlPlaneStagingStatus? {
    val status = config.status?.takeIf { isProgressing(config) } ?: return null
    val heard = heardOf(config = config, generation = status.generation, view = view)
    val rolledBack = status.copy(phase = ControlPlaneStagingStatusPhase.ROLLED_BACK, since = view.at)
    val isRefused = heard.containsValue(false)
    val hasFailed = view.failing != null && view.failing >= view.grace
    return rolledBack.takeIf { isRefused || hasFailed }
        ?: pickedOf(status, view)
        ?: advancedOf(config = config, status = status, view = view, heard = heard)
}

private fun heardOf(config: ControlPlaneConfig, generation: Long, view: StageView): Map<String, Boolean> {
    val name = config.metadata.name
    val heard = view.known.mapNotNull { instance ->
        val acknowledgements = view.acknowledged[instance]?.applied.orEmpty()
        val mine = acknowledgements.firstOrNull { found -> found.config == name && found.generation == generation }
        mine?.let { found -> instance to found.applied }
    }
    return heard.toMap()
}

private fun pickedOf(status: ControlPlaneStagingStatus, view: StageView): ControlPlaneStagingStatus? {
    val picked = view.ready.minOrNull().takeIf { status.canary == null }
    return picked?.let { canary -> status.copy(canary = canary, since = view.at) }
}

private fun advancedOf(
    config: ControlPlaneConfig,
    status: ControlPlaneStagingStatus,
    view: StageView,
    heard: Map<String, Boolean>,
): ControlPlaneStagingStatus? {
    val isProved = { instance: String -> instance in view.ready && heard[instance] == true }
    val covered = view.known.filter { instance -> isCovered(config, instance) }
    val isApplied = status.canary?.let(isProved) == true && covered.all(isProved)
    val isDue = view.held >= intervalOf(config)
    val steps = config.staged?.steps.orEmpty()
    val isLast = status.step >= steps.size
    val promoted = status.copy(
        phase = ControlPlaneStagingStatusPhase.PROMOTED,
        basisPoints = FlagRule.FULL,
        since = view.at,
    )
    val next = promoted.takeIf { isLast } ?: status.copy(
        step = status.step + 1,
        basisPoints = steps.getOrNull(status.step),
        since = view.at,
    )
    return next.takeIf { isDue && isApplied && view.failing == null }
}
