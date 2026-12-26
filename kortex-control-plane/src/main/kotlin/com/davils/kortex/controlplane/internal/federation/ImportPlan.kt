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

package com.davils.kortex.controlplane.internal.federation

import com.davils.kore.core.validation.validate
import com.davils.kortex.controlplane.internal.controller.Slicing
import com.davils.kortex.network.api.controlplane.model.ControlPlaneEndpointSlice
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMetadata
import com.davils.kortex.network.api.controlplane.model.ControlPlaneOrigin
import com.davils.kortex.network.api.controlplane.model.ControlPlanePeering

internal class ImportPlan(
    val written: List<ControlPlaneEndpointSlice>,
    val dropped: List<ControlPlaneEndpointSlice>,
    val isLimited: Boolean,
)

internal fun importPlanOf(
    peering: ControlPlanePeering,
    offered: List<ControlPlaneEndpointSlice>,
    held: List<ControlPlaneEndpointSlice>,
    share: FederationLimits,
): ImportPlan {
    val kept = held.associateBy { slice -> slice.metadata.name }
    val asked = offered.filter { slice -> slice.service in peering.imports && slice.endpoints.isNotEmpty() }
    val usable = asked.mapNotNull { slice -> importedOf(peering, slice) }
    val wanted = usable.associateBy { slice -> slice.metadata.name }
    val heldFirst = compareBy<ControlPlaneEndpointSlice>(
        { slice -> slice.metadata.name !in kept },
        { slice -> slice.metadata.name },
    )
    val accepted = withinShare(wanted.values.sortedWith(heldFirst), share)
    val taken = accepted.map { slice -> slice.metadata.name }.toSet()
    val beyond = wanted.filterKeys { name -> name !in taken }
    val shrunk = beyond.mapNotNull { (name, slice) -> kept[name]?.let { stored -> shrunkTo(stored, slice) } }
    val versioned = (accepted + shrunk).map { slice ->
        kept[slice.metadata.name]?.let { stored -> slice.copy(metadata = stored.metadata) } ?: slice
    }
    val names = versioned.map { slice -> slice.metadata.name }.toSet()
    return ImportPlan(
        written = versioned.filter { slice -> slice != kept[slice.metadata.name] },
        dropped = held.filter { slice -> slice.metadata.name !in names },
        isLimited = accepted.size < asked.size,
    )
}

private fun withinShare(
    slices: List<ControlPlaneEndpointSlice>,
    share: FederationLimits,
): List<ControlPlaneEndpointSlice> {
    var left = share.endpoints
    val fitting = slices.filter { slice ->
        val isFitting = slice.endpoints.size <= left
        if (isFitting) left -= slice.endpoints.size
        isFitting
    }
    return fitting.take(share.slices)
}

private fun shrunkTo(
    stored: ControlPlaneEndpointSlice,
    offered: ControlPlaneEndpointSlice,
): ControlPlaneEndpointSlice? {
    val known = stored.endpoints.map { endpoint -> endpoint.instance }.toSet()
    val remaining = offered.endpoints.filter { endpoint -> endpoint.instance in known }
    return offered.copy(endpoints = remaining).takeIf { remaining.isNotEmpty() }
}

private fun importedOf(peering: ControlPlanePeering, slice: ControlPlaneEndpointSlice): ControlPlaneEndpointSlice? {
    val index = Slicing.indexOf(slice.metadata.name)?.takeIf { found -> found in 0 until Slicing.MAX_SLICES }
    val reachable = slice.endpoints.filter { endpoint -> endpoint.mesh != null }
    val imported = index?.let { found ->
        slice.copy(
            metadata = ControlPlaneMetadata(
                name = Slicing.importedNameOf(cell = peering.cell, service = slice.service, index = found),
            ),
            origin = ControlPlaneOrigin(cell = peering.cell, region = peering.region ?: peering.cell),
            endpoints = reachable.map(::abroadOf),
        )
    }
    return imported?.takeIf { found -> reachable.isNotEmpty() && found.validate(SUBJECT).isValid }
}

private const val SUBJECT: String = "imported endpoint slice"
