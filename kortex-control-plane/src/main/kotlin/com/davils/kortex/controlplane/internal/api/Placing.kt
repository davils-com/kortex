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

package com.davils.kortex.controlplane.internal.api

import com.davils.kortex.controlplane.internal.controller.Slicing
import com.davils.kortex.network.api.controlplane.model.ControlPlaneEndpointSlice
import com.davils.kortex.network.api.controlplane.model.ControlPlaneInstance
import com.davils.kortex.network.api.controlplane.model.ControlPlaneLocality

internal class Placing(val cell: String, val region: String, val zones: Set<String>) {
    fun isKnown(zone: String?): Boolean = zone == null || zones.isEmpty() || zone in zones

    fun placed(instance: ControlPlaneInstance): ControlPlaneInstance {
        val locality = ControlPlaneLocality(cell = cell, region = region, zone = instance.spec.zone)
        return instance.copy(status = instance.status.copy(locality = locality))
    }

    fun seenIn(slices: Map<String, ControlPlaneEndpointSlice>, instance: ControlPlaneInstance): ControlPlaneLocality? {
        val own = slices[Slicing.nameOf(cell = cell, service = instance.spec.service, index = 0)]
        val origin = (own ?: slices.values.firstOrNull { slice -> isListed(slice, instance) })?.origin
        val seen = origin?.let { found ->
            ControlPlaneLocality(cell = found.cell, region = found.region, zone = instance.spec.zone)
        }
        val placed = placed(instance).status.locality.takeIf { slices.values.any(::isOwn) }
        return seen ?: placed ?: instance.status.locality
    }

    private fun isOwn(slice: ControlPlaneEndpointSlice): Boolean =
        slice.origin.cell == cell && slice.origin.region == region

    private fun isListed(slice: ControlPlaneEndpointSlice, instance: ControlPlaneInstance): Boolean =
        slice.service == instance.spec.service &&
            slice.endpoints.any { endpoint -> endpoint.instance == instance.metadata.name }
}
