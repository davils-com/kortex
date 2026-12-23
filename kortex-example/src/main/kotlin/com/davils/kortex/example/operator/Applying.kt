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

package com.davils.kortex.example.operator

import com.davils.kortex.network.api.controlplane.client.ControlPlaneAccessClient
import com.davils.kortex.network.api.controlplane.client.ControlPlaneFleetsClient
import com.davils.kortex.network.api.controlplane.model.ControlPlaneAccessPolicy
import com.davils.kortex.network.api.controlplane.model.ControlPlaneFleet
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMetadata
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneGetAccessPolicyResult
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneGetFleetResult
import com.davils.kortex.network.api.controlplane.operation.ControlPlanePutAccessPolicyResult
import com.davils.kortex.network.api.controlplane.operation.ControlPlanePutFleetResult

internal suspend fun apply(mesh: Mesh) {
    mesh.plan.fleets.forEach { (service, fleet) ->
        apply(mesh, service, fleet)
        admit(mesh, service, fleet)
    }
}

private suspend fun apply(mesh: Mesh, service: String, fleet: FleetPlan) {
    val client = ControlPlaneFleetsClient(mesh.controlPlane)
    val known = (client.getFleet(service) as? ControlPlaneGetFleetResult.Ok)?.body
    val wanted = ControlPlaneFleet(
        metadata = ControlPlaneMetadata(name = service, resourceVersion = known?.run { metadata.resourceVersion }),
        replicas = fleet.replicas,
        minReady = fleet.minReady,
    )
    val put = client.putFleet(service, wanted)
    if (put is ControlPlanePutFleetResult.Ok) return mesh.notes.note("fleet $service: ${fleet.replicas} instances")
    mesh.notes.refuse("fleet $service: ${put.javaClass.simpleName}")
}

private suspend fun admit(mesh: Mesh, service: String, fleet: FleetPlan) {
    val client = ControlPlaneAccessClient(mesh.controlPlane)
    val name = "to-$service"
    val known = (client.getAccessPolicy(name) as? ControlPlaneGetAccessPolicyResult.Ok)?.body
    val policy = ControlPlaneAccessPolicy(
        metadata = ControlPlaneMetadata(name = name, resourceVersion = known?.run { metadata.resourceVersion }),
        target = service,
        sources = fleet.callers,
    )
    val put = client.putAccessPolicy(name, policy)
    val isPut = put is ControlPlanePutAccessPolicyResult.Ok
    if (isPut) return mesh.notes.note("policy $name: called by ${fleet.callers.joinToString()}")
    mesh.notes.refuse("policy $name: ${put.javaClass.simpleName}")
}
