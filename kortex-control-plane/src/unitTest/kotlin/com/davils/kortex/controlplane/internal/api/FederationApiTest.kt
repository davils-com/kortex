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

import com.davils.kore.core.principal.principal
import com.davils.kore.core.principal.withPrincipal
import com.davils.kortex.controlplane.fixture.OPERATOR
import com.davils.kortex.controlplane.fixture.ORDERS_ID
import com.davils.kortex.controlplane.fixture.SECOND
import com.davils.kortex.controlplane.fixture.TRUST_DOMAIN
import com.davils.kortex.controlplane.internal.federation.fixture.OWN_CELL
import com.davils.kortex.controlplane.internal.federation.fixture.PEER_CELL
import com.davils.kortex.controlplane.internal.federation.fixture.PEER_DOMAIN
import com.davils.kortex.controlplane.internal.federation.fixture.bundleOf
import com.davils.kortex.controlplane.internal.federation.fixture.peeringOf
import com.davils.kortex.controlplane.internal.federation.fixture.withFederatedParts
import com.davils.kortex.fixture.pki.TestFederation
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMetadata
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneDeletePeeringResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneDeleteTrustBundleResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneGetPeeringResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneGetTrustBundleResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneListPeeringsResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneListTrustBundlesResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlanePutPeeringResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlanePutTrustBundleResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneWatchPeeringsResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneWatchTrustBundlesResponse
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf

private suspend fun <R> asOperator(block: suspend () -> R): R = withPrincipal(principal(OPERATOR)) { block() }

private suspend fun <R> asOrders(block: suspend () -> R): R = withPrincipal(principal(ORDERS_ID)) { block() }

class FederationApiTest : FunSpec({
    context("the trust bundles") {
        test("take only a bundle of another cell the federation proves, are read by every service and deleted") {
            val federation = TestFederation.create()
            val peer = federation.cell(PEER_DOMAIN)
            val own = federation.cell(TRUST_DOMAIN)
            withFederatedParts(federation) { parts, _ ->
                val api = FederationApi { parts }
                val bundle = federation.bundleOf(peer, sequence = 1L)
                val refused = asOperator { api.putTrustBundle(PEER_CELL, federation.bundleOf(own, sequence = 1L)) }
                refused.shouldBeInstanceOf<ControlPlanePutTrustBundleResponse.BadRequest>()
                asOrders { api.putTrustBundle(PEER_CELL, bundle) }
                    .shouldBeInstanceOf<ControlPlanePutTrustBundleResponse.Forbidden>()
                val written = asOperator { api.putTrustBundle(PEER_CELL, bundle) }
                val version = written.shouldBeInstanceOf<ControlPlanePutTrustBundleResponse.Ok>().body.metadata
                val next = federation.bundleOf(peer, sequence = 2L).copy(metadata = version)
                asOperator { api.putTrustBundle(PEER_CELL, next) }
                    .shouldBeInstanceOf<ControlPlanePutTrustBundleResponse.Ok>()
                val read = asOrders { api.getTrustBundle(PEER_CELL, null) }
                read.shouldBeInstanceOf<ControlPlaneGetTrustBundleResponse.Ok>().body.sequence shouldBe 2L
                asOrders {
                    api.listTrustBundles(
                        null,
                        null,
                        null,
                    )
                }.shouldBeInstanceOf<ControlPlaneListTrustBundlesResponse.Ok>()
                asOrders { api.watchTrustBundles(null) }
                    .shouldBeInstanceOf<ControlPlaneWatchTrustBundlesResponse.Ok>()
                asOperator { api.deleteTrustBundle(PEER_CELL, null) } shouldBe
                    ControlPlaneDeleteTrustBundleResponse.NoContent
            }
        }

        test("refuse every bundle without a federation") {
            val federation = TestFederation.create()
            val peer = federation.cell(PEER_DOMAIN)
            withFederatedParts(null) { parts, _ ->
                val api = FederationApi { parts }
                asOperator { api.putTrustBundle(PEER_CELL, federation.bundleOf(peer, sequence = 1L)) }
                    .shouldBeInstanceOf<ControlPlanePutTrustBundleResponse.BadRequest>()
            }
        }
    }

    context("the peerings") {
        test("are kept by an operator and hidden from the services") {
            withFederatedParts(null) { parts, _ ->
                val api = FederationApi { parts }
                asOperator { api.putPeering(PEER_CELL, peeringOf()) }
                    .shouldBeInstanceOf<ControlPlanePutPeeringResponse.Ok>()
                asOperator { api.getPeering(PEER_CELL, null) }.shouldBeInstanceOf<ControlPlaneGetPeeringResponse.Ok>()
                asOperator {
                    api.listPeerings(
                        null,
                        null,
                        null,
                    )
                }.shouldBeInstanceOf<ControlPlaneListPeeringsResponse.Ok>()
                asOperator { api.watchPeerings(null) }.shouldBeInstanceOf<ControlPlaneWatchPeeringsResponse.Ok>()
                asOrders {
                    api.listPeerings(
                        null,
                        null,
                        null,
                    )
                }.shouldBeInstanceOf<ControlPlaneListPeeringsResponse.Forbidden>()
                asOperator { api.deletePeering(PEER_CELL, null) } shouldBe ControlPlaneDeletePeeringResponse.NoContent
            }
        }

        test("name another cell than the own one, and each cell once") {
            withFederatedParts(null) { parts, _ ->
                val api = FederationApi { parts }
                asOperator { api.putPeering(OWN_CELL, peeringOf(cell = OWN_CELL)) }
                    .shouldBeInstanceOf<ControlPlanePutPeeringResponse.BadRequest>()
                val first = asOperator { api.putPeering(PEER_CELL, peeringOf()) }
                val stored = first.shouldBeInstanceOf<ControlPlanePutPeeringResponse.Ok>().body
                val second = peeringOf().copy(metadata = ControlPlaneMetadata(name = SECOND))
                asOperator { api.putPeering(SECOND, second) }
                    .shouldBeInstanceOf<ControlPlanePutPeeringResponse.Conflict>()
                asOperator { api.putPeering(PEER_CELL, stored) }
                    .shouldBeInstanceOf<ControlPlanePutPeeringResponse.Ok>()
            }
        }
    }
})
