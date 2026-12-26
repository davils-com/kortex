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

package com.davils.kortex.controlplane.fixture

import com.davils.kaddon.core.addon.Addon
import com.davils.kaddon.core.addon.Unconfigured
import com.davils.kaddon.core.addon.UnconfiguredBuilder
import com.davils.kaddon.core.addon.createAddon
import com.davils.kortex.network.api.authority.model.AuthorityBundle
import com.davils.kortex.network.api.authority.operation.AuthorityBundleResponse
import com.davils.kortex.network.api.authority.server.AuthorityTrustRoutes
import com.davils.kortex.network.api.authority.server.AuthorityTrustService
import com.davils.kortex.network.api.controlplane.model.ControlPlaneEndpointSlice
import com.davils.kortex.network.api.controlplane.model.ControlPlaneEndpointSliceList
import com.davils.kortex.network.api.controlplane.model.ControlPlaneError
import com.davils.kortex.network.api.controlplane.model.ControlPlaneErrorCode
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneGetEndpointSliceResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneListEndpointSlicesResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneWatchEndpointSlicesResponse
import com.davils.kortex.network.api.controlplane.server.ControlPlaneEndpointsRoutes
import com.davils.kortex.network.api.controlplane.server.ControlPlaneEndpointsService
import com.davils.kortex.network.server.Exposure
import com.davils.kortex.network.server.RouteContribution
import com.davils.kortex.network.server.Routes
import com.davils.kortex.network.server.Server

private val denied: ControlPlaneError = ControlPlaneError(ControlPlaneErrorCode.DENIED)

private fun trusting(bundle: AuthorityBundle): AuthorityTrustService = object : AuthorityTrustService {
    override suspend fun bundle(): AuthorityBundleResponse = AuthorityBundleResponse.Ok(bundle)
}

private fun paging(pages: List<ControlPlaneEndpointSlice?>): ControlPlaneEndpointsService =
    object : ControlPlaneEndpointsService {
        override suspend fun getEndpointSlice(
            name: String,
            minResourceVersion: Long?,
        ): ControlPlaneGetEndpointSliceResponse = ControlPlaneGetEndpointSliceResponse.Forbidden(denied)

        override suspend fun listEndpointSlices(
            limit: Int?,
            `continue`: String?,
            minResourceVersion: Long?,
        ): ControlPlaneListEndpointSlicesResponse {
            val index = `continue`?.toInt() ?: 0
            val slice = pages[index] ?: return ControlPlaneListEndpointSlicesResponse.Forbidden(denied)
            val next = (index + 1).takeIf { found -> found in pages.indices }
            val page = ControlPlaneEndpointSliceList(
                items = listOf(slice),
                `continue` = next?.toString(),
                resourceVersion = 1L,
            )
            return ControlPlaneListEndpointSlicesResponse.Ok(page)
        }

        override suspend fun watchEndpointSlices(resourceVersion: Long?): ControlPlaneWatchEndpointSlicesResponse =
            ControlPlaneWatchEndpointSlicesResponse.Forbidden(denied)
    }

internal fun offering(
    bundle: AuthorityBundle,
    pages: List<ControlPlaneEndpointSlice?>,
): Addon<UnconfiguredBuilder, Unconfigured, Unit> = createAddon(id = "com.acme.offering") {
    requires(Server)
    val routes = listOf(AuthorityTrustRoutes(trusting(bundle)), ControlPlaneEndpointsRoutes(paging(pages)))
    extend(Routes, RouteContribution(setOf(Exposure.Mesh), routes))
    start { }
}
