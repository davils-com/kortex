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
import com.davils.kore.core.failure.contained
import com.davils.kortex.client.Endpoint
import com.davils.kortex.controlplane.api.model.ControlPlaneEndpoint
import com.davils.kortex.controlplane.api.model.ControlPlaneEndpointSlice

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

internal fun endpointOf(endpoint: ControlPlaneEndpoint, hostId: String?): Endpoint? {
    val isLocal = hostId != null && endpoint.host == hostId
    val address = endpoint.ipc?.takeIf { isLocal }?.let(::ipcAddressOf)
    val mesh = endpoint.mesh?.let { found -> contained { Endpoint.Mesh(found.host, Port(found.port)) } }
    return address?.let(Endpoint::Ipc) ?: mesh?.getOrNull()
}

internal fun endpointsOf(
    slices: Map<String, ControlPlaneEndpointSlice>,
    hostId: String?,
): Map<String, List<Endpoint>> = slices.mapValues { (_, slice) ->
    slice.endpoints.mapNotNull { endpoint -> endpointOf(endpoint, hostId) }
}
