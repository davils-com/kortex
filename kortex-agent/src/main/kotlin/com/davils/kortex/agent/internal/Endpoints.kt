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

package com.davils.kortex.agent.internal

import com.davils.konnect.core.port.Port
import com.davils.konnect.ipc.core.address.IpcAddress
import com.davils.konnect.ipc.core.address.IpcName
import com.davils.konnect.ipc.core.address.IpcScope
import com.davils.kore.core.failure.isolated
import com.davils.kortex.client.Endpoint
import com.davils.kortex.controlplane.api.model.ControlPlaneEndpointSlice
import com.davils.kortex.controlplane.api.model.ControlPlaneOrigin
import com.davils.kortex.controlplane.api.model.ControlPlaneSliceEndpoint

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
): Endpoint? {
    val isLocal = hostId != null && endpoint.host == hostId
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
            )
        }
    }
    return address?.let(Endpoint::Ipc) ?: mesh?.getOrNull()
}

internal fun endpointsOf(
    slices: Map<String, ControlPlaneEndpointSlice>,
    hostId: String?,
    zone: String? = null,
): Map<String, Destinations> {
    val byService = slices.values.groupBy { slice -> slice.service }
    return byService.mapValues { (_, parts) ->
        val all = parts.flatMap { slice -> slice.endpoints.map { endpoint -> endpoint to slice.origin } }
        val serving = all.filter { (endpoint, _) -> endpoint.conditions.serving && !endpoint.conditions.stale }
        val chosen = serving.ifEmpty { all }
        val split = parts.firstNotNullOfOrNull { slice -> slice.split }
        val canary = chosen.filter { (endpoint, _) -> split != null && endpoint.version == split.canary }
        Destinations(
            all = chosen.mapNotNull { (endpoint, origin) -> endpointOf(endpoint, hostId, origin) },
            canary = canary.mapNotNull { (endpoint, origin) -> endpointOf(endpoint, hostId, origin) },
            weight = split?.let { found -> found.weight.takeIf { isGated(found.zones, zone) } ?: 0 },
        )
    }
}

private fun isGated(zones: List<String>?, zone: String?): Boolean = zones.isNullOrEmpty() || zone in zones
