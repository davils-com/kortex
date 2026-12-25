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

package com.davils.kortex.network.server

import com.davils.konnect.core.port.Port
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.core.configuration.IdentityMaterial
import com.davils.kortex.core.configuration.TlsMaterial
import com.davils.kortex.fixture.configuration.MemoryMaterials
import com.davils.kortex.fixture.pki.TestPki
import com.davils.kortex.network.server.fixture.LOOPBACK
import com.davils.kortex.network.server.fixture.publicContext
import com.davils.kortex.network.server.fixture.trustingClient
import com.davils.kortex.network.server.standard.Health
import com.davils.kortex.testing.withTestService
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.ktor.client.request.get
import io.ktor.http.HttpStatusCode
import java.io.IOException
import java.net.Socket
import kotlin.time.Duration.Companion.seconds

private const val LIVE: String = "/health/live"
private const val PATIENCE_MILLIS: Int = 10_000
private const val END: Int = -1

private const val CHAIN: String = "public.pem"
private const val KEY: String = "public.key"
private const val PARTNERS: String = "partners.pem"

class HandshakeIntegrationTest : FunSpec({
    context("a public listener whose section requires a client certificate") {
        test("serves only a client whose certificate leads to its anchors").config(timeout = 30.seconds) {
            val pki = TestPki.create()
            val partners = TestPki.create()
            val source = MemoryMaterials()
            source.identity(certificates = CHAIN, key = KEY, identity = pki.server(LOOPBACK))
            source.anchor(name = PARTNERS, anchor = partners.anchor)
            val material = TlsMaterial(
                identity = IdentityMaterial(certificates = CHAIN, key = KEY),
                anchorNames = listOf(PARTNERS),
            )
            val model = ServerModel(http = ServerHttp(tls = material, isClientCertificateRequired = true))
            val prepared = checkNotNull(ServerSection.prepare(model, source.materials()).getOrNull())
            val builder = ServerBuilder()
            prepared.applyTo(builder)
            val declared = checkNotNull(builder.build().http)
            withTestService(configure = {
                kaddon {
                    install(Server) {
                        http {
                            host = LOOPBACK
                            port = Port(0)
                            tls = declared.tls
                        }
                    }
                    install(Health)
                }
            }) { tested ->
                val port = checkNotNull(checkNotNull(tested.addon(Server)).httpPort)
                val url = "https://$LOOPBACK:$port$LIVE"
                trustingClient(pki, partners.svid("partner")).use { client ->
                    client.get(url).status shouldBe HttpStatusCode.OK
                }
                listOf(null, pki.svid("stranger")).forEach { identity ->
                    trustingClient(pki, identity).use { client -> shouldThrow<IOException> { client.get(url) } }
                }
            }
        }
    }

    context("a listener whose handshakes are fewer than its silent connections") {
        test("still completes a handshake and closes the silent ones").config(timeout = 30.seconds) {
            val pki = TestPki.create()
            val tls = publicContext(pki)
            withTestService(configure = {
                kaddon {
                    install(Server) {
                        maxHandshakes = 2
                        http {
                            host = LOOPBACK
                            port = Port(0)
                            this.tls = tls
                        }
                    }
                    install(Health)
                }
            }) { tested ->
                val port = checkNotNull(checkNotNull(tested.addon(Server)).httpPort)
                val silent = List(size = 3) { Socket(LOOPBACK, port) }
                trustingClient(pki).use { client ->
                    client.get("https://$LOOPBACK:$port$LIVE").status shouldBe HttpStatusCode.OK
                }
                silent.forEach { socket ->
                    socket.soTimeout = PATIENCE_MILLIS
                    socket.use { open -> open.getInputStream().read() shouldBe END }
                }
            }
        }
    }
})
