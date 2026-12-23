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

import com.davils.kortex.network.api.controlplane.client.ControlPlaneFleetsClient
import com.davils.kortex.network.api.controlplane.client.ControlPlaneInstancesClient
import com.davils.kortex.network.api.controlplane.model.ControlPlaneFleet
import com.davils.kortex.network.api.controlplane.model.ControlPlaneInstance
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneDrainInstanceResult
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneListFleetsResult
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneListInstancesResult

internal suspend fun fleets(mesh: Mesh) {
    val listed = ControlPlaneFleetsClient(mesh.controlPlane).listFleets()
    val fleets = (listed as? ControlPlaneListFleetsResult.Ok)?.run { body.items }
    fleets?.forEach { fleet -> mesh.notes.note(lineOf(fleet)) }
    fleets ?: mesh.notes.refuse("fleets: ${listed.javaClass.simpleName}")
}

internal suspend fun instances(mesh: Mesh) {
    val listed = ControlPlaneInstancesClient(mesh.controlPlane).listInstances()
    val instances = (listed as? ControlPlaneListInstancesResult.Ok)?.run { body.items }
    instances?.forEach { instance -> mesh.notes.note(lineOf(instance)) }
    instances ?: mesh.notes.refuse("instances: ${listed.javaClass.simpleName}")
}

internal suspend fun drain(mesh: Mesh, words: List<String>) {
    val host = words.firstOrNull().orEmpty()
    val client = ControlPlaneInstancesClient(mesh.controlPlane)
    val listed = client.listInstances()
    val instances = (listed as? ControlPlaneListInstancesResult.Ok)?.run { body.items }.orEmpty()
    val found = instances.firstOrNull { instance -> host in setOf(hostOf(instance), addressOf(instance)) }
    val name = found?.run { metadata.name } ?: return mesh.notes.refuse(
        "drain needs the host of an instance, and none runs on '$host'",
    )
    val drained = client.drainInstance(name)
    val isDrained = drained is ControlPlaneDrainInstanceResult.NoContent
    if (isDrained) mesh.notes.note("$host drains and then stops")
    if (!isDrained) mesh.notes.refuse("$host keeps running: ${drained.javaClass.simpleName}")
}

private fun lineOf(fleet: ControlPlaneFleet): String {
    val status = fleet.status ?: return "${fleet.metadata.name} unobserved wanted=${fleet.replicas}"
    return "${fleet.metadata.name} ${status.condition} wanted=${fleet.replicas} needed=${fleet.minReady} " +
        "registered=${status.registered} ready=${status.ready} draining=${status.draining} stale=${status.stale}"
}

private fun lineOf(instance: ControlPlaneInstance): String {
    val spec = instance.spec
    return "${spec.service} ${addressOf(instance)} ready=${instance.status.ready} ${instance.metadata.name}"
}

private fun hostOf(instance: ControlPlaneInstance): String {
    val mesh = instance.spec.endpoint.mesh
    return mesh?.host.orEmpty()
}

private fun addressOf(instance: ControlPlaneInstance): String {
    val mesh = instance.spec.endpoint.mesh
    return "${hostOf(instance)}:${mesh?.port ?: 0}"
}
