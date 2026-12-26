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
package com.davils.kortex.controlplane.internal.controller

import com.davils.kortex.network.api.controlplane.model.ControlPlaneEndpointSlice
import com.davils.kortex.network.api.controlplane.model.ControlPlaneInstance
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMetadata
import com.davils.kortex.network.api.controlplane.model.ControlPlaneOrigin
import com.davils.kortex.network.api.controlplane.model.ControlPlaneSliceEndpoint
import com.davils.kortex.network.api.controlplane.model.ControlPlaneSplit
import kotlin.time.Instant

private const val NO_INDEX: Int = -1

internal data class Planning(
    val origin: ControlPlaneOrigin,
    val policy: DampeningPolicy,
    val now: Instant,
    val isPanicking: Boolean,
    val packing: Packing = Packing(),
)

internal fun Planning.planOf(
    service: String,
    members: List<ControlPlaneInstance>,
    existing: List<ControlPlaneEndpointSlice>,
    split: ControlPlaneSplit?,
): Planned {
    val next = Dampening.next(
        previous = existing.flatMap { slice -> slice.endpoints },
        instances = members,
        now = now,
        policy = policy,
        isPanicking = isPanicking,
    )
    val indexed = existing.associateBy { slice -> Slicing.indexOf(slice.metadata.name) ?: NO_INDEX }
    val size = (indexed.keys.maxOrNull() ?: NO_INDEX) + 1
    val previous = List(size) { index -> indexed[index]?.endpoints.orEmpty().map { endpoint -> endpoint.instance } }
    val packed = Slicing.pack(
        previous = previous,
        desired = next,
        perSlice = packing.perSlice,
        maxSlices = packing.maxSlices,
    )
    val desired = packed.slices.mapIndexed { index, endpoints ->
        val slice = sliceOf(service = service, index = index, endpoints = endpoints, existing = indexed[index])
        slice.copy(split = split)
    }
    val written = desired.filterIndexed { index, slice -> isWritten(desired = slice, existing = indexed[index]) }
    val emptied = desired.indices.filter { index -> desired[index].endpoints.isEmpty() }.mapNotNull(indexed::get)
    val beyond = indexed.filterKeys { index -> index >= packed.slices.size || index == NO_INDEX }
    return Planned(written = written, dropped = emptied + beyond.values, overflow = packed.overflow)
}

private fun isWritten(desired: ControlPlaneEndpointSlice, existing: ControlPlaneEndpointSlice?): Boolean {
    val isMoved = existing != null && existing.origin != desired.origin
    val isChanged = existing == null || existing.endpoints != desired.endpoints || existing.split != desired.split
    return desired.endpoints.isNotEmpty() && (isMoved || isChanged)
}

private fun Planning.sliceOf(
    service: String,
    index: Int,
    endpoints: List<ControlPlaneSliceEndpoint>,
    existing: ControlPlaneEndpointSlice?,
): ControlPlaneEndpointSlice {
    val version = existing?.run { metadata.resourceVersion }
    val name = Slicing.nameOf(cell = origin.cell, service = service, index = index)
    val metadata = ControlPlaneMetadata(name = name, resourceVersion = version)
    return ControlPlaneEndpointSlice(metadata = metadata, service = service, origin = origin, endpoints = endpoints)
}
