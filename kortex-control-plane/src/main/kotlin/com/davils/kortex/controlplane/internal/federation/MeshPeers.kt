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

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.map
import com.davils.kore.core.outcome.mapFailure
import com.davils.kortex.controlplane.TrustBundleRefusal
import com.davils.kortex.controlplane.internal.registry.RegistryLimits
import com.davils.kortex.network.api.controlplane.client.ControlPlaneEndpointsClient
import com.davils.kortex.network.api.controlplane.model.ControlPlaneEndpointSlice
import com.davils.kortex.network.api.controlplane.model.ControlPlaneEndpointSliceList
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMetadata
import com.davils.kortex.network.api.controlplane.model.ControlPlanePeering
import com.davils.kortex.network.api.controlplane.model.ControlPlaneTrustBundle
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneListEndpointSlicesResult
import com.davils.kortex.network.client.ServiceClients
import com.davils.kortex.network.enrollment.EnrollmentFailure
import com.davils.kortex.network.enrollment.trustBundle
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.x509.Certificates

internal class MeshPeers(private val clients: ServiceClients, private val crypto: Crypto) : Peers {
    private val pem: Certificates = Certificates(crypto)

    override suspend fun bundleOf(peering: ControlPlanePeering): Outcome<ControlPlaneTrustBundle, TrustBundleRefusal> {
        val offered = trustBundle(clients = clients, crypto = crypto, service = peering.authority)
        val bundle = offered.map { found ->
            ControlPlaneTrustBundle(
                metadata = ControlPlaneMetadata(name = peering.cell),
                cell = peering.cell,
                region = peering.region,
                trustDomain = peering.trustDomain,
                certificates = found.anchors.map(pem::encodePem),
                sequence = found.sequence,
            )
        }
        return bundle.mapFailure(::refusalOf)
    }

    private fun refusalOf(failure: EnrollmentFailure): TrustBundleRefusal = when (failure) {
        EnrollmentFailure.Refused, EnrollmentFailure.Denied -> TrustBundleRefusal.Refused
        EnrollmentFailure.Malformed, EnrollmentFailure.Unusable -> TrustBundleRefusal.Unreadable
        EnrollmentFailure.Unreachable, EnrollmentFailure.Unavailable -> TrustBundleRefusal.Unreachable
    }

    override suspend fun slicesOf(peering: ControlPlanePeering): List<ControlPlaneEndpointSlice>? {
        val endpoints = ControlPlaneEndpointsClient(clients.api(peering.controlPlane))
        val slices = mutableListOf<ControlPlaneEndpointSlice>()
        var page = endpoints.pageOf(null)
        while (page != null) {
            slices += page.items
            val token = page.`continue`?.takeIf { slices.size <= RegistryLimits.MAX_LISTED } ?: break
            page = endpoints.pageOf(token)
        }
        return slices.toList().takeIf { page != null && slices.size <= RegistryLimits.MAX_LISTED }
    }

    private suspend fun ControlPlaneEndpointsClient.pageOf(token: String?): ControlPlaneEndpointSliceList? {
        val answer = listEndpointSlices(limit = PAGE_ITEMS, `continue` = token)
        return (answer as? ControlPlaneListEndpointSlicesResult.Ok)?.body
    }

    private companion object {
        private const val PAGE_ITEMS: Int = 500
    }
}
