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

import com.davils.konnect.core.port.Port
import com.davils.kortex.controlplane.fixture.CONTROL_PLANE
import com.davils.kortex.controlplane.fixture.LOOPBACK
import com.davils.kortex.controlplane.fixture.stalling
import com.davils.kortex.fixture.pki.TestFederation
import com.davils.kortex.fixture.pki.federatedClient
import com.davils.kortex.fixture.pki.federatedServer
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMetadata
import com.davils.kortex.network.api.controlplane.model.ControlPlanePeering
import com.davils.kortex.network.client.Clients
import com.davils.kortex.network.server.Server
import com.davils.kortex.testing.withTestService
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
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
import kotlin.concurrent.atomics.incrementAndFetch
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

private const val CELL_A: String = "cell-a"
private const val CELL_B: String = "cell-b"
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

@OptIn(ExperimentalAtomicApi::class)
class MeshPeersIntegrationTest : FunSpec({
    context("a peer that answers slowly") {
        listOf("one byte at a time" to ::dripped, "with a long Retry-After" to ::postponed).forEach { (way, answer) ->
            test("$way holds up an exchange no longer than the patience of the federation").config(
                timeout = 30.seconds,
            ) {
                val federation = TestFederation.create()
                val own = federation.cell("$CELL_A.test")
                val peer = federation.cell("$CELL_B.test")
                val served = peer.federatedServer(CONTROL_PLANE, listOf(own))
                val reach = own.federatedClient(service = CONTROL_PLANE, peer = peer, peerService = CONTROL_PLANE)
                val asked = AtomicInt(0)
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
                        install(
                            stalling { call ->
                                asked.incrementAndFetch()
                                answer(call)
                            },
                        )
                    }
                }) { slow ->
                    val port = checkNotNull(checkNotNull(slow.addon(Server)).meshPort)
                    withTestService(name = CONTROL_PLANE, configure = {
                        kaddon {
                            install(Clients) {
                                tls = reach
                                target(CONTROL_PLANE) { mesh(host = LOOPBACK, port = Port(port)) }
                            }
                        }
                    }) { tested ->
                        val clients = checkNotNull(tested.addon(Clients))
                        val peers = MeshPeers(clients = clients, crypto = federation.crypto)
                        val peering = ControlPlanePeering(
                            metadata = ControlPlaneMetadata(name = CELL_B),
                            cell = CELL_B,
                            trustDomain = "$CELL_B.test",
                            authority = "authority",
                            controlPlane = CONTROL_PLANE,
                            imports = emptyList(),
                            exports = emptyList(),
                        )
                        val began = TimeSource.Monotonic.markNow()
                        offeredWithin(patience) { peers.slicesOf(peering) }.shouldBeNull()
                        (began.elapsedNow() < tolerance) shouldBe true
                        (asked.load() >= 1) shouldBe true
                    }
                }
            }
        }
    }
})
