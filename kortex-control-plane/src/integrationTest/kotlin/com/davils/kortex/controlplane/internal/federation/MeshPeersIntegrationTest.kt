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

import com.davils.kaddon.core.addon.Addon
import com.davils.kaddon.core.addon.Unconfigured
import com.davils.kaddon.core.addon.UnconfiguredBuilder
import com.davils.konnect.core.port.Port
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.controlplane.authority.internal.api.textOf
import com.davils.kortex.controlplane.fixture.CONTROL_PLANE
import com.davils.kortex.controlplane.fixture.LOOPBACK
import com.davils.kortex.controlplane.fixture.offering
import com.davils.kortex.controlplane.fixture.stalling
import com.davils.kortex.fixture.pki.TestFederation
import com.davils.kortex.fixture.pki.TestPki
import com.davils.kortex.fixture.pki.federatedClient
import com.davils.kortex.fixture.pki.federatedServer
import com.davils.kortex.network.api.authority.model.AuthorityBundle
import com.davils.kortex.network.api.controlplane.model.ControlPlaneEndpointSlice
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMetadata
import com.davils.kortex.network.api.controlplane.model.ControlPlaneOrigin
import com.davils.kortex.network.api.controlplane.model.ControlPlanePeering
import com.davils.kortex.network.client.Clients
import com.davils.kortex.network.server.Server
import com.davils.kortex.testing.withTestService
import com.davils.krypt.x509.Certificates
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondTextWriter
import kotlinx.coroutines.delay
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.plusAssign
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

private const val CELL_A: String = "cell-a"
private const val CELL_B: String = "cell-b"
private const val PEER_DOMAIN: String = "$CELL_B.test"
private const val REGION: String = "eu"
private const val FIRST_SLICE: String = "orders-b-000"
private const val SEQUENCE: Long = 7L
private const val DRIPS: Int = 100
private const val LONG_PENALTY: String = "60"

private val patience = 4.seconds
private val tolerance = 9.seconds

private suspend fun dripped(call: ApplicationCall) {
    call.respondTextWriter {
        repeat(DRIPS) {
            write(" ")
            flush()
            delay(100.milliseconds)
        }
    }
}

private suspend fun postponed(call: ApplicationCall) {
    call.response.header(name = HttpHeaders.RetryAfter, value = LONG_PENALTY)
    call.respond(HttpStatusCode.ServiceUnavailable)
}

private val peering: ControlPlanePeering = ControlPlanePeering(
    metadata = ControlPlaneMetadata(name = CELL_B),
    cell = CELL_B,
    trustDomain = PEER_DOMAIN,
    region = REGION,
    authority = CONTROL_PLANE,
    controlPlane = CONTROL_PLANE,
    imports = emptyList(),
    exports = emptyList(),
)

private fun bundleOf(peer: TestPki): AuthorityBundle =
    AuthorityBundle(authorities = listOf(textOf(peer.certificate)), sequence = SEQUENCE)

private fun sliceOf(name: String): ControlPlaneEndpointSlice = ControlPlaneEndpointSlice(
    metadata = ControlPlaneMetadata(name = name),
    service = "orders",
    origin = ControlPlaneOrigin(cell = CELL_B, region = REGION),
    endpoints = emptyList(),
)

private suspend fun withPeer(
    federation: TestFederation,
    peer: TestPki,
    answering: Addon<UnconfiguredBuilder, Unconfigured, Unit>,
    block: suspend (MeshPeers) -> Unit,
) {
    val own = federation.cell("$CELL_A.test")
    val served = peer.federatedServer(CONTROL_PLANE, listOf(own))
    val reach = own.federatedClient(service = CONTROL_PLANE, peer = peer, peerService = CONTROL_PLANE)
    withTestService(name = CONTROL_PLANE, configure = {
        kaddon {
            install(Server) {
                drainTimeout = 1.seconds
                mesh {
                    host = LOOPBACK
                    port = Port(0)
                    tls = served
                }
            }
            install(answering)
        }
    }) { answered ->
        val port = checkNotNull(checkNotNull(answered.addon(Server)).meshPort)
        withTestService(name = CONTROL_PLANE, configure = {
            kaddon {
                install(Clients) {
                    tls = reach
                    target(CONTROL_PLANE) { mesh(host = LOOPBACK, port = Port(port)) }
                }
            }
        }) { tested ->
            val clients = checkNotNull(tested.addon(Clients))
            block(MeshPeers(clients = clients, crypto = federation.crypto))
        }
    }
}

@OptIn(ExperimentalAtomicApi::class)
class MeshPeersIntegrationTest : FunSpec({
    context("a peer that answers slowly") {
        listOf("one byte at a time" to ::dripped, "with a long Retry-After" to ::postponed).forEach { (way, answer) ->
            test("$way holds up an exchange no longer than the patience of the federation").config(
                timeout = 30.seconds,
            ) {
                val federation = TestFederation.create()
                val asked = AtomicInt(0)
                val answering = stalling { call ->
                    asked += 1
                    answer(call)
                }
                withPeer(federation, federation.cell(PEER_DOMAIN), answering) { peers ->
                    val began = TimeSource.Monotonic.markNow()
                    offeredWithin(patience) { peers.slicesOf(peering) }.shouldBeNull()
                    (began.elapsedNow() < tolerance) shouldBe true
                    (asked.load() >= 1) shouldBe true
                }
            }
        }
    }

    context("a peer that answers") {
        test("offers its trust bundle and the slices of every page").config(timeout = 30.seconds) {
            val federation = TestFederation.create()
            val peer = federation.cell(PEER_DOMAIN)
            val slices = listOf(sliceOf(FIRST_SLICE), sliceOf("orders-b-001"))
            withPeer(federation, peer, offering(bundleOf(peer), slices)) { peers ->
                peers.slicesOf(peering) shouldBe slices
                val offered = peers.bundleOf(peering)
                val bundle = offered.getOrNull().shouldNotBeNull()
                bundle.cell shouldBe CELL_B
                bundle.region shouldBe REGION
                bundle.trustDomain shouldBe peer.trustDomain.name
                bundle.sequence shouldBe SEQUENCE
                val certificates = Certificates(federation.crypto)
                bundle.certificates shouldBe listOf(certificates.encodePem(peer.certificate))
            }
        }

        test("offers no slices when one of its pages is refused").config(timeout = 30.seconds) {
            val federation = TestFederation.create()
            val peer = federation.cell(PEER_DOMAIN)
            withPeer(federation, peer, offering(bundleOf(peer), listOf(sliceOf(FIRST_SLICE), null))) { peers ->
                peers.slicesOf(peering).shouldBeNull()
            }
        }
    }
})
