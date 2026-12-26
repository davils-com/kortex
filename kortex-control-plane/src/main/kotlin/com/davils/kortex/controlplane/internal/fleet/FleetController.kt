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
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.controlplane.ControlPlaneEvent
import com.davils.kortex.controlplane.ControlPlaneFailure
import com.davils.kortex.controlplane.internal.api.Parts
import com.davils.kortex.controlplane.internal.controller.Faults
import com.davils.kortex.controlplane.internal.registry.Fence
import com.davils.kortex.network.api.controlplane.model.ControlPlaneEndpointSlice
import com.davils.kortex.network.api.controlplane.model.ControlPlaneInstance
import kotlin.time.Clock

internal class FleetController(
    private val parts: Parts,
    private val clock: Clock,
    private val faults: Faults = Faults(parts.report),
) {
    suspend fun tick(fence: Fence) {
        val instances = parts.instanceCache.snapshot
        val slices = parts.sliceCache.snapshot
        val fleets = parts.fleetCache.snapshot
        val isSeeing = instances.isSynced && slices.isSynced && fleets.items.isNotEmpty()
        if (!isSeeing) return
        val members = instances.items.values.groupBy { instance -> instance.spec.service }
        val own = slices.items.values.filter { slice -> slice.origin.cell == parts.locality.cell }
        val endpoints = own.groupBy { slice -> slice.service }
        fleets.items.keys.forEach { name ->
            faults.contained(work = WORK, subject = name) {
                counted(
                    name = name,
                    members = members[name].orEmpty(),
                    slices = endpoints[name].orEmpty(),
                    fence = fence,
                )
            }
        }
    }

    private suspend fun counted(
        name: String,
        members: List<ControlPlaneInstance>,
        slices: List<ControlPlaneEndpointSlice>,
        fence: Fence,
    ) {
        val stored = parts.fleets.get(name)
        val fleet = stored.getOrNull()?.resource ?: return
        val now = clock.now().toEpochMilliseconds()
        val status = statusOf(fleet = fleet, members = members, slices = slices, now = now)
        if (status == fleet.status) return
        val written = parts.fleets.put(resource = fleet.copy(status = status), fence = fence)
        check(written.failureOrNull() != ControlPlaneFailure.Invalid) { "The registry refuses the status of a fleet" }
        val isMovedOn = written is Outcome.Success && status.condition != fleet.status?.condition
        if (isMovedOn) parts.report(ControlPlaneEvent.FleetTransitioned(fleet = name, condition = status.condition))
    }

    companion object {
        const val WORK: String = "fleets"
    }
}
