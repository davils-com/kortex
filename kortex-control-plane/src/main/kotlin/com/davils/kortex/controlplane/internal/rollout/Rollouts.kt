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
    weight = rollout.steps.first().weight,
)
