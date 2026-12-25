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

import com.davils.kortex.network.client.Endpoint

internal data class Located(
    val zone: String?,
    val cell: String? = null,
    val region: String? = null,
    val former: String? = null,
)

internal fun Located.movedTo(next: Located): Located {
    val left = cell?.takeIf { known -> known != next.cell } ?: former
    return next.copy(former = left?.takeIf { known -> known != next.cell })
}

internal fun Located.seen(endpoints: List<Endpoint>): List<Endpoint> {
    if (former == null) return endpoints
    return endpoints.map { endpoint -> renamed(endpoint) }.distinct()
}

internal fun Located.isLeftBy(endpoints: Collection<Endpoint>): Boolean =
    endpoints.none { endpoint -> endpoint is Endpoint.Mesh && endpoint.cell == former }

private fun Located.renamed(endpoint: Endpoint): Endpoint {
    val mesh = (endpoint as? Endpoint.Mesh)?.takeIf { found -> found.cell == former } ?: return endpoint
    return Endpoint.Mesh(
        host = mesh.host,
        port = mesh.port,
        zone = mesh.zone,
        cell = cell,
        region = region,
        weight = mesh.weight,
        isStale = mesh.isStale,
    )
}
