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

import com.davils.kore.core.principal.principal
import com.davils.kore.core.principal.withPrincipal
import com.davils.kortex.controlplane.fixture.ORDERS_ID
import com.davils.kortex.controlplane.fixture.PAYMENTS
import com.davils.kortex.controlplane.fixture.awaitThat
import com.davils.kortex.controlplane.internal.api.EndpointsApi
import com.davils.kortex.controlplane.internal.api.Parts
import com.davils.kortex.controlplane.internal.federation.fixture.OWN_CELL
import com.davils.kortex.controlplane.internal.federation.fixture.PEER_CONTROL_PLANE
import com.davils.kortex.controlplane.internal.federation.fixture.peeringOf
import com.davils.kortex.controlplane.internal.federation.fixture.sliceOf
import com.davils.kortex.controlplane.internal.federation.fixture.withFederatedParts
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneListEndpointSlicesResponse
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf

private const val EXPORTED: String = "orders-a-000"

private fun Parts.exportsOfPeer(): List<String>? {
    val peering = peeringCache.snapshot.items.values
        .single()
    return peering.exports
}

class ExportsTest : FunSpec({
    context("the endpoint slices a peer lists") {
        test("are the slices of this cell of the services its peering exports and nothing else") {
            withFederatedParts(null) { parts, _ ->
                parts.peerings.put(peeringOf())
                parts.endpointSlices.put(sliceOf(name = EXPORTED, cell = OWN_CELL))
                parts.endpointSlices.put(sliceOf(name = "payments-a-000", service = PAYMENTS, cell = OWN_CELL))
                parts.endpointSlices.put(sliceOf(name = "orders-b-000"))
                awaitThat { parts.peeringCache.snapshot.items.size == 1 }
                val api = EndpointsApi { parts }
                val listed = withPrincipal(principal(PEER_CONTROL_PLANE)) { api.listEndpointSlices(null, null, null) }
                val names = listed.shouldBeInstanceOf<ControlPlaneListEndpointSlicesResponse.Ok>().body.items
                names.map { slice -> slice.metadata.name } shouldBe listOf(EXPORTED)
                val stored = parts.peeringCache.snapshot.items.values
                    .single()
                parts.peerings.put(peeringOf(exports = null).copy(metadata = stored.metadata))
                awaitThat { parts.exportsOfPeer() == null }
                val none = withPrincipal(principal(PEER_CONTROL_PLANE)) { api.listEndpointSlices(null, null, null) }
                none.shouldBeInstanceOf<ControlPlaneListEndpointSlicesResponse.Ok>().body.items shouldBe emptyList()
            }
        }

        test("are refused to a caller of another trust domain that is not the control plane of a peering") {
            withFederatedParts(null) { parts, _ ->
                parts.peerings.put(peeringOf())
                awaitThat { parts.peeringCache.snapshot.items.size == 1 }
                val api = EndpointsApi { parts }
                listOf("spiffe://cell-b.test/node/control-plane", "spiffe://cell-b.test/service/control-plane/extra")
                    .forEach { id ->
                        val refused = withPrincipal(principal(id)) { api.listEndpointSlices(null, null, null) }
                        refused.shouldBeInstanceOf<ControlPlaneListEndpointSlicesResponse.Forbidden>()
                    }
                val stranger = withPrincipal(principal("spiffe://cell-c.test/service/control-plane")) {
                    api.listEndpointSlices(null, null, null)
                }
                stranger.shouldBeInstanceOf<ControlPlaneListEndpointSlicesResponse.Forbidden>()
                val service = withPrincipal(principal("spiffe://cell-b.test/service/orders")) {
                    api.listEndpointSlices(null, null, null)
                }
                service.shouldBeInstanceOf<ControlPlaneListEndpointSlicesResponse.Forbidden>()
                parts.exports.foreignOf(null) shouldBe null
                parts.exports.foreignOf("not an id") shouldBe null
                parts.exports.foreignOf(ORDERS_ID) shouldBe null
            }
        }
    }
})
