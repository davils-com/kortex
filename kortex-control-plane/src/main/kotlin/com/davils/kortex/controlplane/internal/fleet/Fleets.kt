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

package com.davils.kortex.controlplane.internal.fleet

import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.controlplane.ControlPlaneFailure
import com.davils.kortex.network.api.controlplane.model.ControlPlaneEndpointSlice
import com.davils.kortex.network.api.controlplane.model.ControlPlaneFleet
import com.davils.kortex.network.api.controlplane.model.ControlPlaneFleetCondition
import com.davils.kortex.network.api.controlplane.model.ControlPlaneFleetStatus
import com.davils.kortex.network.api.controlplane.model.ControlPlaneInstance

internal fun isConsistent(fleet: ControlPlaneFleet): Boolean = fleet.minReady <= fleet.replicas

internal fun governed(
    fleet: ControlPlaneFleet,
    stored: ControlPlaneFleet?,
): Outcome<ControlPlaneFleet, ControlPlaneFailure> {
    if (!isConsistent(fleet)) return Outcome.Failure(ControlPlaneFailure.Invalid)
    return Outcome.Success(fleet.copy(status = stored?.status))
}

internal fun isLeaving(instance: ControlPlaneInstance): Boolean =
    instance.status.draining == true || instance.status.terminating == true

internal fun isTaking(instance: ControlPlaneInstance): Boolean = instance.status.ready && !isLeaving(instance)

internal fun statusOf(
    fleet: ControlPlaneFleet,
    members: List<ControlPlaneInstance>,
    slices: List<ControlPlaneEndpointSlice>,
    now: Long,
): ControlPlaneFleetStatus {
    val registered = members.count { instance -> !isLeaving(instance) }
    val ready = members.count(::isTaking)
    val condition = conditionOf(fleet = fleet, registered = registered, ready = ready)
    val before = fleet.status?.takeIf { known -> known.condition == condition }
    return ControlPlaneFleetStatus(
        condition = condition,
        registered = registered,
        ready = ready,
        draining = members.size - registered,
        stale = slices.sumOf { slice -> slice.endpoints.count { endpoint -> endpoint.conditions.stale } },
        since = before?.since ?: now,
    )
}

private fun conditionOf(fleet: ControlPlaneFleet, registered: Int, ready: Int): ControlPlaneFleetCondition =
    ControlPlaneFleetCondition.UNAVAILABLE.takeIf { ready < fleet.minReady }
        ?: ControlPlaneFleetCondition.DEGRADED.takeIf { ready < fleet.replicas }
        ?: ControlPlaneFleetCondition.SURPLUS.takeIf { registered > fleet.replicas }
        ?: ControlPlaneFleetCondition.MET
