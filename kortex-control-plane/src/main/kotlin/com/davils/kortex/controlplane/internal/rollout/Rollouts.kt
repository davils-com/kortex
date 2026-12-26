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
import com.davils.kortex.controlplane.ControlPlaneFailure
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRollout
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRolloutPhase
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRolloutStatus

internal fun isProgressing(rollout: ControlPlaneRollout): Boolean =
    rollout.status?.phase != ControlPlaneRolloutPhase.PROMOTED &&
        rollout.status?.phase != ControlPlaneRolloutPhase.ROLLEDBACK

internal fun isEnded(rollout: ControlPlaneRollout): Boolean = !isProgressing(rollout)

internal fun isJudged(rollout: ControlPlaneRollout): Boolean =
    isProgressing(rollout) && rollout.status?.phase != ControlPlaneRolloutPhase.PAUSED

internal fun pausedOf(rollout: ControlPlaneRollout): ControlPlaneRollout? {
    val status = rollout.status ?: startOf(rollout)
    val paused = rollout.copy(status = status.copy(phase = ControlPlaneRolloutPhase.PAUSED))
    return paused.takeIf { status.phase == ControlPlaneRolloutPhase.PROGRESSING }
}

internal fun resumedOf(rollout: ControlPlaneRollout): ControlPlaneRollout? {
    val status = rollout.status ?: startOf(rollout)
    val resumed = rollout.copy(status = status.copy(phase = ControlPlaneRolloutPhase.PROGRESSING))
    return resumed.takeIf { status.phase == ControlPlaneRolloutPhase.PAUSED }
}

internal fun abortedOf(rollout: ControlPlaneRollout): ControlPlaneRollout? {
    val status = rollout.status ?: startOf(rollout)
    val aborted = rollout.copy(status = status.copy(phase = ControlPlaneRolloutPhase.ROLLEDBACK, weight = 0))
    return aborted.takeIf { isProgressing(rollout) }
}

internal fun promotedOf(rollout: ControlPlaneRollout): ControlPlaneRollout? {
    val status = rollout.status ?: startOf(rollout)
    val ended = status.copy(phase = ControlPlaneRolloutPhase.PROMOTED, step = rollout.steps.size, weight = ALL)
    return rollout.copy(status = ended).takeIf { isProgressing(rollout) }
}

internal fun startOf(rollout: ControlPlaneRollout): ControlPlaneRolloutStatus = ControlPlaneRolloutStatus(
    phase = ControlPlaneRolloutPhase.PROGRESSING,
    step = 0,
    weight = rollout.steps.firstOrNull()?.weight ?: 0,
)

internal fun fittedTo(rollout: ControlPlaneRollout, status: ControlPlaneRolloutStatus): ControlPlaneRolloutStatus {
    val step = status.step.coerceAtMost(rollout.steps.lastIndex).coerceAtLeast(0)
    val weight = rollout.steps.getOrNull(step)?.weight ?: status.weight
    val isRunning = isProgressing(rollout.copy(status = status))
    return status.copy(step = step, weight = weight).takeIf { isRunning } ?: status
}

internal fun governedOf(
    body: ControlPlaneRollout,
    stored: ControlPlaneRollout?,
): Outcome<ControlPlaneRollout, ControlPlaneFailure> {
    val isSameRelease = stored?.service == body.service && stored.canary == body.canary
    val isRunning = stored != null && isProgressing(stored)
    val kept = stored?.status?.takeIf { isSameRelease }
    val governed = body.copy(status = kept?.let { status -> fittedTo(body, status) } ?: startOf(body))
    val isRefused = isRunning && !isSameRelease
    return Outcome.Failure(ControlPlaneFailure.Conflict).takeIf { isRefused } ?: Outcome.Success(governed)
}

internal fun isClashing(rollout: ControlPlaneRollout, other: ControlPlaneRollout): Boolean =
    rollout.service == other.service && isProgressing(rollout) && isProgressing(other)

internal fun runningOf(rollouts: Collection<ControlPlaneRollout>, service: String): ControlPlaneRollout? {
    val running = rollouts.filter { rollout -> rollout.service == service && isProgressing(rollout) }
    return running.minByOrNull { rollout -> rollout.metadata.name }
}
