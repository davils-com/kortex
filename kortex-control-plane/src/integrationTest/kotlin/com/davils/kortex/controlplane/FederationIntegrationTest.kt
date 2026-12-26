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

package com.davils.kortex.controlplane

import com.davils.konnect.core.port.Port
import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.controlplane.etcd.Etcd
import com.davils.kortex.controlplane.fixture.CONTROL_PLANE
import com.davils.kortex.controlplane.fixture.LOOPBACK
import com.davils.kortex.controlplane.fixture.OPERATOR
import com.davils.kortex.controlplane.fixture.ORDERS
import com.davils.kortex.controlplane.fixture.instanceOf
import com.davils.kortex.controlplane.fixture.withCaller
import com.davils.kortex.controlplane.internal.federation.MeshPeers
import com.davils.kortex.core.Service
import com.davils.kortex.fixture.etcd.memory
import com.davils.kortex.fixture.etcd.withMemoryEtcd
import com.davils.kortex.fixture.pki.TestFederation
import com.davils.kortex.fixture.pki.TestPki
import com.davils.kortex.fixture.pki.federatedClient
import com.davils.kortex.fixture.pki.federatedServer
import com.davils.kortex.network.api.controlplane.client.ControlPlaneEndpointsClient
import com.davils.kortex.network.api.controlplane.client.ControlPlaneFederationClient
import com.davils.kortex.network.api.controlplane.client.ControlPlaneInstancesClient
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMetadata
import com.davils.kortex.network.api.controlplane.model.ControlPlanePeering
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneDeletePeeringResult
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneListEndpointSlicesResult
import com.davils.kortex.network.api.controlplane.operation.ControlPlanePutInstanceResult
import com.davils.kortex.network.api.controlplane.operation.ControlPlanePutPeeringResult
import com.davils.kortex.network.client.Clients
import com.davils.kortex.network.client.ServiceClients
import com.davils.kortex.network.server.Server
import com.davils.kortex.testing.withTestService
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val SPEC_TIMEOUT: Long = 120_000L
private const val CELL_A: String = "cell-a"
private const val CELL_B: String = "cell-b"
private const val INSTANCE: String = "0193f0a0-0000-7000-8000-0000000000b1"
private const val SHORT_TTL: Int = 10
private const val DOMAIN_A: String = "$CELL_A.test"
private const val DOMAIN_B: String = "$CELL_B.test"

private val patience = 40.seconds
private val poll = 100.milliseconds

private val TestPki.cell: String get() = trustDomain.name.substringBefore(".")

private fun peeringOf(
    peer: TestPki,
    imports: List<String>,
    exports: List<String>,
    ttlSeconds: Int? = null,
): ControlPlanePeering = ControlPlanePeering(
    metadata = ControlPlaneMetadata(name = peer.cell),
    cell = peer.cell,
    trustDomain = peer.trustDomain.name,
    authority = "authority",
    controlPlane = CONTROL_PLANE,
    imports = imports,
    exports = exports,
    importTtlSeconds = ttlSeconds,
)

private suspend fun <R> withCell(
    own: TestPki,
    peer: TestPki,
    federation: TestFederation,
    peerPort: Int?,
    block: suspend (Int, Service) -> R,
): R {
    val tls = own.federatedServer(CONTROL_PLANE, listOf(peer))
    val reach = own.federatedClient(service = CONTROL_PLANE, peer = peer, peerService = CONTROL_PLANE)
    return withMemoryEtcd { etcd ->
        withTestService(name = CONTROL_PLANE, configure = {
            kaddon {
                install(Server) {
                    drainTimeout = 1.seconds
                    mesh {
                        host = LOOPBACK
                        port = Port(0)
                        this.tls = tls
                    }
                }
                install(Etcd) { memory(etcd) }
                peerPort?.let { found ->
                    install(Clients) {
                        this.tls = reach
                        target(CONTROL_PLANE) { mesh(host = LOOPBACK, port = Port(found)) }
                    }
                }
                install(ControlPlane) {
                    trustDomain = own.trustDomain.name
                    cell = own.cell
                    region = own.cell
                    admin(own.idOf(OPERATOR).text)
                    leadership = 2.seconds
                    federationRoots = listOf(federation.certificate)
                    crypto = federation.crypto
                }
            }
        }) { tested -> block(checkNotNull(checkNotNull(tested.addon(Server)).meshPort), tested) }
    }
}

private suspend fun ServiceClients.sliceCells(): List<String> {
    val found = ControlPlaneEndpointsClient(api(CONTROL_PLANE)).listEndpointSlices()
    val listed = found as? ControlPlaneListEndpointSlicesResult.Ok ?: return emptyList()
    return listed.body.items
        .filter { slice -> slice.service == ORDERS }
        .map { slice -> slice.origin.cell }
}

private suspend fun ServiceClients.awaitCells(expected: List<String>) {
    withTimeout(patience) {
        while (sliceCells() != expected) delay(poll)
    }
}

class FederationIntegrationTest : FunSpec({
    timeout = SPEC_TIMEOUT

    context("two cells of one federation") {
        test("import the endpoints the other cell exports through the control plane it peers with") {
            val federation = TestFederation.create()
            val a = federation.cell(DOMAIN_A)
            val b = federation.cell(DOMAIN_B)
            withCell(own = b, peer = a, federation = federation, peerPort = null) { portB, _ ->
                b.withCaller(OPERATOR, portB) { clients ->
                    val federated = ControlPlaneFederationClient(clients.api(CONTROL_PLANE))
                    val peering = peeringOf(a, imports = emptyList(), exports = listOf(ORDERS))
                    federated.putPeering(CELL_A, peering).shouldBeInstanceOf<ControlPlanePutPeeringResult.Ok>()
                }
                b.withCaller(ORDERS, portB) { clients ->
                    val instances = ControlPlaneInstancesClient(clients.api(CONTROL_PLANE))
                    val put = instances.putInstance(INSTANCE, instanceOf(name = INSTANCE, service = ORDERS))
                    put.shouldBeInstanceOf<ControlPlanePutInstanceResult.Ok>()
                    clients.awaitCells(listOf(CELL_B))
                }
                val reach = a.federatedClient(service = ORDERS, peer = b, peerService = CONTROL_PLANE)
                withTestService(name = ORDERS, configure = {
                    kaddon {
                        install(Clients) {
                            tls = reach
                            target(CONTROL_PLANE) { mesh(host = LOOPBACK, port = Port(portB)) }
                        }
                    }
                }) { tested ->
                    val peers = MeshPeers(clients = checkNotNull(tested.addon(Clients)), crypto = federation.crypto)
                    val peering = peeringOf(b, imports = listOf(ORDERS), exports = emptyList())
                    peers.slicesOf(peering).shouldBeNull()
                    peers.bundleOf(peering) shouldBe Outcome.Failure(TrustBundleRefusal.Unreachable)
                }
                withCell(own = a, peer = b, federation = federation, peerPort = portB) { portA, _ ->
                    a.withCaller(OPERATOR, portA) { clients ->
                        val federated = ControlPlaneFederationClient(clients.api(CONTROL_PLANE))
                        val peering = peeringOf(b, imports = listOf(ORDERS), exports = emptyList())
                        federated.putPeering(CELL_B, peering).shouldBeInstanceOf<ControlPlanePutPeeringResult.Ok>()
                    }
                    a.withCaller(ORDERS, portA) { clients -> clients.awaitCells(listOf(CELL_B)) }
                }
            }
        }

        test("keep the imports of a peer that went silent until their time to live passed") {
            val federation = TestFederation.create()
            val a = federation.cell(DOMAIN_A)
            val b = federation.cell(DOMAIN_B)
            withCell(own = b, peer = a, federation = federation, peerPort = null) { portB, cellB ->
                b.exporting(portB, peer = a)
                withCell(own = a, peer = b, federation = federation, peerPort = portB) { portA, _ ->
                    a.importing(portA, peer = b)
                    a.withCaller(ORDERS, portA) { clients ->
                        clients.awaitCells(listOf(CELL_B))
                        cellB.stop()
                        clients.sliceCells() shouldBe listOf(CELL_B)
                        clients.awaitCells(emptyList())
                    }
                }
            }
        }

        test("drop the imports of a peer as soon as its peering is deleted") {
            val federation = TestFederation.create()
            val a = federation.cell(DOMAIN_A)
            val b = federation.cell(DOMAIN_B)
            withCell(own = b, peer = a, federation = federation, peerPort = null) { portB, _ ->
                b.exporting(portB, peer = a)
                withCell(own = a, peer = b, federation = federation, peerPort = portB) { portA, _ ->
                    a.importing(portA, peer = b)
                    a.withCaller(ORDERS, portA) { clients -> clients.awaitCells(listOf(CELL_B)) }
                    a.withCaller(OPERATOR, portA) { clients ->
                        val federated = ControlPlaneFederationClient(clients.api(CONTROL_PLANE))
                        federated.deletePeering(CELL_B).shouldBeInstanceOf<ControlPlaneDeletePeeringResult.NoContent>()
                    }
                    a.withCaller(ORDERS, portA) { clients -> clients.awaitCells(emptyList()) }
                }
            }
        }
    }
})

private suspend fun TestPki.exporting(port: Int, peer: TestPki) {
    withCaller(OPERATOR, port) { clients ->
        val federated = ControlPlaneFederationClient(clients.api(CONTROL_PLANE))
        val peering = peeringOf(peer, imports = emptyList(), exports = listOf(ORDERS))
        federated.putPeering(peer.cell, peering).shouldBeInstanceOf<ControlPlanePutPeeringResult.Ok>()
    }
    withCaller(ORDERS, port) { clients ->
        val instances = ControlPlaneInstancesClient(clients.api(CONTROL_PLANE))
        val put = instances.putInstance(INSTANCE, instanceOf(name = INSTANCE, service = ORDERS))
        put.shouldBeInstanceOf<ControlPlanePutInstanceResult.Ok>()
    }
}

private suspend fun TestPki.importing(port: Int, peer: TestPki) {
    withCaller(OPERATOR, port) { clients ->
        val federated = ControlPlaneFederationClient(clients.api(CONTROL_PLANE))
        val peering = peeringOf(peer = peer, imports = listOf(ORDERS), exports = emptyList(), ttlSeconds = SHORT_TTL)
        federated.putPeering(peer.cell, peering).shouldBeInstanceOf<ControlPlanePutPeeringResult.Ok>()
    }
}
