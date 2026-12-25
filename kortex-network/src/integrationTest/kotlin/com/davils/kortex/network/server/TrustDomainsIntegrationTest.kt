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
import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.core.configuration.Configured
import com.davils.kortex.core.configuration.IdentityMaterial
import com.davils.kortex.core.configuration.TlsMaterial
import com.davils.kortex.fixture.configuration.MemoryMaterials
import com.davils.kortex.fixture.pki.TestPki
import com.davils.kortex.network.server.fixture.LOOPBACK
import com.davils.kortex.network.server.fixture.WHOAMI_PATH
import com.davils.kortex.network.server.fixture.meshClientOf
import com.davils.kortex.network.server.fixture.whoami
import com.davils.kortex.testing.withTestService
import com.davils.krypt.tls.TlsContext
import com.davils.krypt.tls.TlsRole
import com.davils.krypt.x509.path.TrustAnchor
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import java.io.IOException

private const val PROD: String = "prod.example"
private const val PARTNER: String = "partner.example"
private const val SERVICE: String = "orders"
private const val OPERATOR: String = "operator"
private const val CERTIFICATES: String = "svid.pem"
private const val KEY: String = "svid.key"

private val material: TlsMaterial = TlsMaterial(
    identity = IdentityMaterial(certificates = CERTIFICATES, key = KEY),
    anchorNames = listOf("prod-ca.pem", "prod-ca-next.pem"),
    domainAnchorNames = mapOf(PARTNER to listOf("partner-ca.pem")),
)

private suspend fun listenerOf(prod: TestPki, next: TrustAnchor, partner: TrustAnchor): TlsContext {
    val source = MemoryMaterials()
    source.identity(certificates = CERTIFICATES, key = KEY, identity = prod.svid(SERVICE))
    source.anchor(name = "prod-ca.pem", anchor = prod.anchor)
    source.anchor(name = "prod-ca-next.pem", anchor = next)
    source.anchor(name = "partner-ca.pem", anchor = partner)
    val mesh = ServerMesh(tls = material, trustDomainNames = listOf(PROD, PARTNER))
    val prepared = ServerSection.prepare(ServerModel(mesh = mesh), source.materials())
    val configured = prepared.shouldBeInstanceOf<Outcome.Success<Configured<ServerBuilder>>>().value
    val builder = ServerBuilder()
    configured.applyTo(builder)
    return checkNotNull(builder.build().mesh).context
}

private suspend fun callerOf(prod: TestPki, issuer: TestPki, port: Int): String {
    val context = prod.context(role = TlsRole.Client, identity = issuer.svid(OPERATOR)) {
        applicationProtocols = listOf("h2", "http/1.1")
        isHostnameVerified = false
    }
    return meshClientOf(context).use { client -> client.get("https://$LOOPBACK:$port$WHOAMI_PATH").bodyAsText() }
}

class TrustDomainsIntegrationTest : FunSpec({
    context("a mesh listener that trusts the authorities of two trust domains") {
        test("accepts the services of each and refuses one whose identity the other authority issued") {
            val prod = TestPki.create(PROD)
            val next = TestPki.create(PROD)
            val forging = TestPki.create(PROD)
            val tls = listenerOf(prod = prod, next = next.anchor, partner = forging.anchor)
            withTestService(name = SERVICE, configure = {
                kaddon {
                    install(Server) {
                        mesh {
                            host = LOOPBACK
                            port = Port(0)
                            this.tls = tls
                        }
                    }
                    install(whoami())
                }
            }) { tested ->
                val port = checkNotNull(checkNotNull(tested.addon(Server)).meshPort)
                callerOf(prod = prod, issuer = prod, port = port) shouldBe prod.idOf(OPERATOR).text
                callerOf(prod = prod, issuer = next, port = port) shouldBe prod.idOf(OPERATOR).text
                shouldThrow<IOException> { callerOf(prod = prod, issuer = forging, port = port) }
            }
        }

        test("accepts a service the authority of its own trust domain issued") {
            val prod = TestPki.create(PROD)
            val partner = TestPki.create(PARTNER)
            val tls = listenerOf(prod = prod, next = prod.anchor, partner = partner.anchor)
            withTestService(name = SERVICE, configure = {
                kaddon {
                    install(Server) {
                        mesh {
                            host = LOOPBACK
                            port = Port(0)
                            this.tls = tls
                        }
                    }
                    install(whoami())
                }
            }) { tested ->
                val port = checkNotNull(checkNotNull(tested.addon(Server)).meshPort)
                callerOf(prod = prod, issuer = partner, port = port) shouldBe partner.idOf(OPERATOR).text
            }
        }
    }
})
