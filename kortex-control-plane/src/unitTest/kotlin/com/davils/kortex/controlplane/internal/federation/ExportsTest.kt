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

import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.getOrNull
import com.davils.kore.core.principal.principal
import com.davils.kore.core.principal.withPrincipal
import com.davils.kortex.controlplane.ControlPlaneFailure
import com.davils.kortex.controlplane.fixture.ORDERS_ID
import com.davils.kortex.controlplane.fixture.PAYMENTS
import com.davils.kortex.controlplane.fixture.awaitThat
import com.davils.kortex.controlplane.fixture.withParts
import com.davils.kortex.controlplane.internal.api.Desk
import com.davils.kortex.controlplane.internal.api.EndpointsApi
import com.davils.kortex.controlplane.internal.api.Parts
import com.davils.kortex.controlplane.internal.federation.fixture.CONTROL_PLANE
import com.davils.kortex.controlplane.internal.federation.fixture.OWN_CELL
import com.davils.kortex.controlplane.internal.federation.fixture.PEER_CONTROL_PLANE
import com.davils.kortex.controlplane.internal.federation.fixture.peered
import com.davils.kortex.controlplane.internal.federation.fixture.peeringOf
import com.davils.kortex.controlplane.internal.federation.fixture.sliceOf
import com.davils.kortex.controlplane.internal.federation.fixture.withFederatedParts
import com.davils.kortex.controlplane.internal.registry.Kinds
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneListEndpointSlicesResponse
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.sync.Semaphore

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
                val own = sliceOf(name = EXPORTED, cell = OWN_CELL)
                val hosted = own.endpoints.map { endpoint -> endpoint.copy(host = "node-1", ipc = "user:orders") }
                parts.endpointSlices.put(own.copy(endpoints = hosted))
                parts.endpointSlices.put(sliceOf(name = "payments-a-000", service = PAYMENTS, cell = OWN_CELL))
                parts.endpointSlices.put(sliceOf(name = "orders-b-000"))
                awaitThat { parts.peeringCache.snapshot.items.size == 1 }
                val api = EndpointsApi { parts }
                val listed = withPrincipal(principal(PEER_CONTROL_PLANE)) { api.listEndpointSlices(null, null, null) }
                val names = listed.shouldBeInstanceOf<ControlPlaneListEndpointSlicesResponse.Ok>().body.items
                names.map { slice -> slice.metadata.name } shouldBe listOf(EXPORTED)
                val endpoints = names.flatMap { slice -> slice.endpoints }
                endpoints.map { endpoint -> endpoint.host to endpoint.ipc } shouldBe listOf(null to null)
                val stored = parts.peeringCache.snapshot.items.values
                    .single()
                parts.peerings.put(peeringOf(exports = null).copy(metadata = stored.metadata))
                awaitThat { parts.exportsOfPeer() == null }
                val none = withPrincipal(principal(PEER_CONTROL_PLANE)) { api.listEndpointSlices(null, null, null) }
                none.shouldBeInstanceOf<ControlPlaneListEndpointSlicesResponse.Ok>().body.items shouldBe emptyList()
            }
        }

        test("come from the cache, and from etcd only within the bound of the other lists while it is not loaded") {
            withFederatedParts(null) { parts, etcd ->
                parts.peered(peeringOf())
                val stored = checkNotNull(parts.endpointSlices.put(sliceOf(EXPORTED, cell = OWN_CELL)).getOrNull())
                awaitThat { stored in parts.sliceCache.snapshot.items.values }
                val api = EndpointsApi { parts }

                suspend fun listed() =
                    withPrincipal(principal(PEER_CONTROL_PLANE)) { api.listEndpointSlices(null, null, null) }
                val before = etcd.calls["range"] ?: 0
                val answer = listed().shouldBeInstanceOf<ControlPlaneListEndpointSlicesResponse.Ok>().body
                answer.items.size shouldBe 1
                etcd.calls["range"] shouldBe before + 1
            }
            withParts { parts, _ ->
                val desk = Desk(
                    resources = parts.endpointSlices,
                    kind = Kinds.endpointSlices,
                    authorizer = parts.authorizer,
                    cache = parts.sliceCache,
                    fallbacks = Semaphore(permits = 1, acquiredPermits = 1),
                )
                desk.whole().failureOrNull() shouldBe ControlPlaneFailure.Unavailable
            }
        }

        test("are listed by the identity of its control plane when its target has another name") {
            withFederatedParts(null) { parts, _ ->
                parts.peered(peeringOf().copy(controlPlane = "control-plane-b", identity = CONTROL_PLANE))
                val api = EndpointsApi { parts }
                withPrincipal(principal(PEER_CONTROL_PLANE)) { api.listEndpointSlices(null, null, null) }
                    .shouldBeInstanceOf<ControlPlaneListEndpointSlicesResponse.Ok>()
                withPrincipal(principal("${PEER_CONTROL_PLANE}-b")) { api.listEndpointSlices(null, null, null) }
                    .shouldBeInstanceOf<ControlPlaneListEndpointSlicesResponse.Forbidden>()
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
