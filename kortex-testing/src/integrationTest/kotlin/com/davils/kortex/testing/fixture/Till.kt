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

package com.davils.kortex.testing.fixture

import com.davils.kaddon.core.addon.Addon
import com.davils.kaddon.core.addon.Unconfigured
import com.davils.kaddon.core.addon.UnconfiguredBuilder
import com.davils.kaddon.core.addon.createAddon
import com.davils.kapi.runtime.server.operation.CredentialSource
import com.davils.kapi.runtime.server.operation.Operation
import com.davils.kapi.runtime.server.operation.Routes
import com.davils.kapi.runtime.server.operation.SchemeUse
import com.davils.kapi.runtime.server.reply.reply
import com.davils.konnect.core.port.Port
import com.davils.kortex.addon.authguard.Assurance
import com.davils.kortex.addon.authguard.AuthGuard
import com.davils.kortex.addon.authguard.permission.AttributeKind
import com.davils.kortex.fixture.pki.TestPki
import com.davils.kortex.fixture.pki.meshClient
import com.davils.kortex.fixture.pki.meshServer
import com.davils.kortex.network.client.Clients
import com.davils.kortex.network.server.Exposure
import com.davils.kortex.network.server.RouteContribution
import com.davils.kortex.network.server.Server
import com.davils.kortex.testing.TestIssuer
import com.davils.kortex.testing.withTestIssuer
import com.davils.kortex.testing.withTestService
import com.davils.krypt.tls.TlsRole
import io.ktor.client.HttpClient
import io.ktor.client.engine.java.Java
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import kotlin.time.Duration.Companion.milliseconds
import com.davils.kortex.network.server.Routes as RoutePoint
import java.net.http.HttpClient as JdkHttpClient

private const val HTTP_1_1: String = "http/1.1"
private const val PAID: Int = 204
private const val DENIED: Int = 403

internal class Till private constructor(
    val issuer: TestIssuer,
    private val client: HttpClient,
    private val address: String,
    private val signedIn: List<Assurance?>,
) {
    val last: Assurance? get() = signedIn.last()

    suspend fun pay(token: String): Int {
        val response = client.get(address) { bearerAuth(token) }
        return response.status.value
    }

    companion object {
        const val AGENT: String = "payment"
        const val PAY: String = "payment.pay"
        const val AMOUNT: String = "amount"
        private const val ASKED: Long = 100

        suspend fun open(block: suspend (Till) -> Unit) {
            val pki = TestPki.create()
            val mesh = pki.meshServer(TestIssuer.NAME)
            withTestIssuer(tls = mesh) { issuer -> serve(pki, issuer, block) }
        }

        private suspend fun serve(pki: TestPki, issuer: TestIssuer, block: suspend (Till) -> Unit) {
            val signedIn = mutableListOf<Assurance?>()
            val calling = pki.meshClient(service = AGENT, peer = TestIssuer.NAME)
            val open = pki.context(TlsRole.Server, pki.server()) { applicationProtocols = listOf(HTTP_1_1) }
            withTestService(name = AGENT, configure = {
                kaddon {
                    install(Clients) {
                        tls = calling
                        target(TestIssuer.NAME) { mesh(host = TestPki.HOST, port = Port(issuer.port)) }
                    }
                    install(Server) {
                        http {
                            host = TestPki.HOST
                            port = Port(0)
                            tls = open
                        }
                    }
                    install(AuthGuard) {
                        updateTime = 100.milliseconds
                        permissions { permission(PAY) { attribute(AMOUNT, AttributeKind.Number) } }
                    }
                    install(paying(signedIn))
                }
            }) { service ->
                val port = checkNotNull(checkNotNull(service.addon(Server)).httpPort)
                clientOf(pki).use { client ->
                    val address = "https://${TestPki.HOST}:$port/pay"
                    block(Till(issuer = issuer, client = client, address = address, signedIn = signedIn))
                }
            }
        }

        private fun paying(levels: MutableList<Assurance?>): Addon<UnconfiguredBuilder, Unconfigured, String> =
            createAddon(id = "com.acme.payment") {
                val guard = requires(AuthGuard)
                val use = SchemeUse(scheme = "auth", source = CredentialSource.Bearer, scopes = setOf(PAY))
                val security = listOf(listOf(use))
                val pay = Operation(name = "pay", method = "GET", path = "/pay", security = security) {
                    val session = guard.get()
                    levels += session.caller()?.assurance
                    val decision = session.permissions.check(PAY) { attribute(AMOUNT, ASKED) }
                    reply(PAID.takeIf { decision.isAllowed } ?: DENIED) { }
                }
                val routes = object : Routes {
                    override val operations: List<Operation> = listOf(pay)
                }
                extend(RoutePoint, RouteContribution(setOf(Exposure.Public), listOf(routes)))
                start { AGENT }
            }

        private fun clientOf(pki: TestPki): HttpClient {
            val context = pki.context(role = TlsRole.Client) { applicationProtocols = listOf(HTTP_1_1) }
            return HttpClient(Java) {
                engine {
                    protocolVersion = JdkHttpClient.Version.HTTP_1_1
                    config {
                        sslContext(context.sslContext)
                        sslParameters(context.parameters(TestPki.HOST))
                    }
                }
            }
        }
    }
}
