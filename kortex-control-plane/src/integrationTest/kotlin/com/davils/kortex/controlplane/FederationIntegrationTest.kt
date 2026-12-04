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
import com.davils.kortex.client.Clients
import com.davils.kortex.client.ServiceClients
import com.davils.kortex.controlplane.api.client.ControlPlaneEndpointsClient
import com.davils.kortex.controlplane.api.client.ControlPlaneFederationClient
import com.davils.kortex.controlplane.api.client.ControlPlaneInstancesClient
import com.davils.kortex.controlplane.api.model.ControlPlaneMetadata
import com.davils.kortex.controlplane.api.model.ControlPlanePeering
import com.davils.kortex.controlplane.api.operation.ControlPlaneListEndpointSlicesResult
import com.davils.kortex.controlplane.api.operation.ControlPlanePutInstanceResult
import com.davils.kortex.controlplane.api.operation.ControlPlanePutPeeringResult
import com.davils.kortex.controlplane.fixture.CONTROL_PLANE
import com.davils.kortex.controlplane.fixture.LOOPBACK
import com.davils.kortex.controlplane.fixture.OPERATOR
import com.davils.kortex.controlplane.fixture.ORDERS
import com.davils.kortex.controlplane.fixture.instanceOf
import com.davils.kortex.controlplane.fixture.withCaller
import com.davils.kortex.controlplane.internal.federation.MeshPeers
import com.davils.kortex.etcd.Etcd
import com.davils.kortex.fixture.etcd.memory
import com.davils.kortex.fixture.etcd.withMemoryEtcd
import com.davils.kortex.fixture.pki.TestFederation
import com.davils.kortex.fixture.pki.TestPki
import com.davils.kortex.fixture.pki.federatedClient
import com.davils.kortex.fixture.pki.federatedServer
import com.davils.kortex.server.Server
import com.davils.kortex.testing.withTestService
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val SPEC_TIMEOUT: Long = 120_000L
private const val CELL_A: String = "cell-a"
private const val CELL_B: String = "cell-b"
private const val INSTANCE: String = "0193f0a0-0000-7000-8000-0000000000b1"

private val patience = 20.seconds
private val poll = 100.milliseconds

private val TestPki.cell: String get() = trustDomain.name.substringBefore(".")

private fun peeringOf(peer: TestPki, imports: List<String>, exports: List<String>): ControlPlanePeering =
    ControlPlanePeering(
        metadata = ControlPlaneMetadata(name = peer.cell),
        cell = peer.cell,
        trustDomain = peer.trustDomain.name,
        authority = "authority",
        controlPlane = CONTROL_PLANE,
        imports = imports,
        exports = exports,
    )

private suspend fun <R> withCell(
    own: TestPki,
    peer: TestPki,
    federation: TestFederation,
    peerPort: Int?,
    block: suspend (Int) -> R,
): R {
    val tls = own.federatedServer(CONTROL_PLANE, listOf(peer))
    val reach = own.federatedClient(service = CONTROL_PLANE, peer = peer, peerService = CONTROL_PLANE)
    return withMemoryEtcd { etcd ->
        withTestService(name = CONTROL_PLANE, configure = {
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
        }) { tested -> block(checkNotNull(checkNotNull(tested.plugin(Server)).meshPort)) }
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
            val a = federation.cell("$CELL_A.test")
            val b = federation.cell("$CELL_B.test")
            withCell(own = b, peer = a, federation = federation, peerPort = null) { portB ->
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
                    install(Clients) {
                        tls = reach
                        target(CONTROL_PLANE) { mesh(host = LOOPBACK, port = Port(portB)) }
                    }
                }) { tested ->
                    val peers = MeshPeers(clients = checkNotNull(tested.plugin(Clients)), crypto = federation.crypto)
                    val peering = peeringOf(b, imports = listOf(ORDERS), exports = emptyList())
                    peers.slicesOf(peering).shouldBeNull()
                    peers.bundleOf(peering).shouldBeNull()
                }
                withCell(own = a, peer = b, federation = federation, peerPort = portB) { portA ->
                    a.withCaller(OPERATOR, portA) { clients ->
                        val federated = ControlPlaneFederationClient(clients.api(CONTROL_PLANE))
                        val peering = peeringOf(b, imports = listOf(ORDERS), exports = emptyList())
                        federated.putPeering(CELL_B, peering).shouldBeInstanceOf<ControlPlanePutPeeringResult.Ok>()
                    }
                    a.withCaller(ORDERS, portA) { clients -> clients.awaitCells(listOf(CELL_B)) }
                }
            }
        }
    }
})
