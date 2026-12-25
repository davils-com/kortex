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

package com.davils.kortex.agent.internal

import com.davils.konnect.core.port.Port
import com.davils.konnect.ipc.core.address.IpcAddress
import com.davils.konnect.ipc.core.address.IpcName
import com.davils.konnect.ipc.core.address.IpcScope
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.failure.isolated
import com.davils.kortex.core.flags.bucketOf
import com.davils.kortex.network.api.controlplane.model.ControlPlaneEndpointSlice
import com.davils.kortex.network.api.controlplane.model.ControlPlaneOrigin
import com.davils.kortex.network.api.controlplane.model.ControlPlaneSliceEndpoint
import com.davils.kortex.network.api.controlplane.model.ControlPlaneSplit
import com.davils.kortex.network.api.controlplane.model.ControlPlaneSplitBy
import com.davils.kortex.network.client.Endpoint

private const val SCHEME_SEPARATOR: Char = ':'

private fun namedOf(text: String, scope: IpcScope): IpcAddress? =
    IpcName.parseOrNull(text)?.let { name -> IpcAddress.Named(name = name, scope = scope) }

private fun pipeOf(text: String): IpcAddress? {
    val name = text.takeIf(IpcAddress.WindowsPipe::isValid)
    return name?.let(IpcAddress::WindowsPipe)
}

private val parsers: Map<String, (String) -> IpcAddress?> = mapOf(
    "user" to { text -> namedOf(text, IpcScope.User) },
    "system" to { text -> namedOf(text, IpcScope.System) },
    "pipe" to ::pipeOf,
)

internal fun ipcAddressOf(text: String): IpcAddress? {
    val scheme = text.substringBefore(SCHEME_SEPARATOR, missingDelimiterValue = "")
    return parsers[scheme]?.invoke(text.substringAfter(SCHEME_SEPARATOR))
}

internal fun endpointOf(
    endpoint: ControlPlaneSliceEndpoint,
    hostId: String?,
    origin: ControlPlaneOrigin? = null,
    cell: String? = null,
): Endpoint? {
    val isOwn = cell == null || origin == null || origin.cell == cell
    val isLocal = isOwn && hostId != null && endpoint.host == hostId
    val isStale = endpoint.conditions.stale
    val address = endpoint.ipc?.takeIf { isLocal }?.let(::ipcAddressOf)
    val mesh = endpoint.mesh?.let { found ->
        isolated {
            Endpoint.Mesh(
                host = found.host,
                port = Port(found.port),
                zone = endpoint.zone,
                cell = origin?.cell,
                region = origin?.region,
                weight = endpoint.weight ?: 1,
                isStale = isStale,
            )
        }
    }
    return address?.let { found -> Endpoint.Ipc(address = found, isStale = isStale) } ?: mesh?.getOrNull()
}

private const val ALL_POINTS: Int = 10_000

internal fun endpointsOf(
    slices: Map<String, ControlPlaneEndpointSlice>,
    hostId: String?,
    zone: String? = null,
    caller: String? = null,
    cell: String? = null,
): Map<String, Destinations> {
    val byService = slices.values.groupBy { slice -> slice.service }
    return byService.mapValues { (_, parts) ->
        val byCell = parts.groupBy { slice -> slice.origin.cell }
        Destinations(
            byCell.values.map { ofCell ->
                val split = ofCell.firstNotNullOfOrNull { slice -> slice.split }
                val weight = split?.let { found -> weightOf(split = found, zone = zone, caller = caller) }
                cellDestinationsOf(slices = ofCell, split = split, weight = weight) { endpoint, origin ->
                    endpointOf(endpoint = endpoint, hostId = hostId, origin = origin, cell = cell)
                }
            },
        )
    }
}

private fun cellDestinationsOf(
    slices: List<ControlPlaneEndpointSlice>,
    split: ControlPlaneSplit?,
    weight: Int?,
    endpointOf: (ControlPlaneSliceEndpoint, ControlPlaneOrigin) -> Endpoint?,
): CellDestinations {
    val all = slices.flatMap { slice -> slice.endpoints.map { endpoint -> endpoint to slice.origin } }
    val serving = all.filter { (endpoint, _) -> endpoint.conditions.serving && !endpoint.conditions.stale }
    val excluded = split?.excluded.orEmpty()
    val admitted = serving.filter { (endpoint, _) -> endpoint.version !in excluded }
    val chosen = admitted.ifEmpty { serving }.ifEmpty { all }
    val ofCanary = chosen.filter { (endpoint, _) -> split != null && endpoint.version == split.canary }
    return CellDestinations(
        all = chosen.mapNotNull { (endpoint, origin) -> endpointOf(endpoint, origin) },
        canary = ofCanary.mapNotNull { (endpoint, origin) -> endpointOf(endpoint, origin) },
        weight = weight,
    )
}

private fun isGated(zones: List<String>?, zone: String?): Boolean = zones.isNullOrEmpty() || zone in zones

private fun weightOf(split: ControlPlaneSplit, zone: String?, caller: String?): Int {
    val gated = split.weight.takeIf { isGated(split.zones, zone) } ?: 0
    val isByCaller = split.splitBy == ControlPlaneSplitBy.CALLERS
    if (!isByCaller) return gated
    val bucket = bucketOf(salt = split.seed.orEmpty(), key = caller.orEmpty())
    return ALL_POINTS.takeIf { bucket < gated } ?: 0
}
