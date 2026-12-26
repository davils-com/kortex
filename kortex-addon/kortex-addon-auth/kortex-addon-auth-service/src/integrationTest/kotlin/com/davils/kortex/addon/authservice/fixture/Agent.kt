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

package com.davils.kortex.addon.authservice.fixture

import com.davils.konnect.core.port.Port
import com.davils.kortex.addon.authguard.AuthGuard
import com.davils.kortex.addon.authguard.AuthGuardBuilder
import com.davils.kortex.addon.authguard.AuthGuardSession
import com.davils.kortex.fixture.pki.TestPki
import com.davils.kortex.fixture.pki.meshServer
import com.davils.kortex.network.client.Clients
import com.davils.kortex.network.server.Server
import com.davils.kortex.testing.withTestService
import com.davils.krypt.tls.TlsContext
import com.davils.krypt.tls.TlsRole
import com.davils.krypt.tls.peer.SpiffeAuthorizer
import io.ktor.client.HttpClient
import io.ktor.client.engine.java.Java
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import kotlin.time.Duration.Companion.milliseconds
import java.net.http.HttpClient as JdkHttpClient

private const val LOOPBACK: String = "127.0.0.1"
private const val HTTP_1_1: String = "http/1.1"

internal class Agent private constructor(
    private val client: HttpClient,
    private val port: Int,
    val meshPort: Int,
    val guard: AuthGuardSession,
) {
    suspend fun get(path: String, token: String?): Answer =
        Answer.of(client.get("https://$LOOPBACK:$port$path") { token?.let { found -> bearerAuth(found) } })

    companion object {
        suspend fun serve(
            name: String,
            pki: TestPki,
            others: Map<String, Int>,
            configure: AuthGuardBuilder.() -> Unit = {},
            block: suspend (Agent) -> Unit,
        ) {
            val open = pki.context(TlsRole.Server, pki.server(LOOPBACK)) { applicationProtocols = listOf(HTTP_1_1) }
            val mesh = pki.meshServer(name)
            val calling = callerOf(pki, name)
            withTestService(name = name, configure = {
                kaddon {
                    install(Clients) {
                        tls = calling
                        others.forEach { (service, port) ->
                            target(service) { mesh(host = LOOPBACK, port = Port(port)) }
                        }
                    }
                    install(Server) {
                        http {
                            host = LOOPBACK
                            port = Port(0)
                            tls = open
                        }
                        mesh {
                            host = LOOPBACK
                            port = Port(0)
                            tls = mesh
                        }
                    }
                    install(AuthGuard) {
                        updateTime = 100.milliseconds
                        permissions {
                            scope("orders.read")
                            permission("$name.cancel") { title = "Cancel an order" }
                        }
                        configure()
                    }
                    install(agentRoutes())
                }
            }) { service ->
                val listeners = checkNotNull(service.addon(Server))
                val guard = checkNotNull(service.addon(AuthGuard))
                clientOf(pki).use { client ->
                    val agent = Agent(
                        client = client,
                        port = checkNotNull(listeners.httpPort),
                        meshPort = checkNotNull(listeners.meshPort),
                        guard = guard,
                    )
                    block(agent)
                }
            }
        }

        suspend fun callerOf(pki: TestPki, name: String): TlsContext =
            pki.context(role = TlsRole.Client, identity = pki.svid(name)) {
                isHostnameVerified = false
                authorizer = SpiffeAuthorizer.trustDomains(pki.bundles, pki.trustDomain)
                applicationProtocols = listOf("h2", HTTP_1_1)
            }

        private fun clientOf(pki: TestPki): HttpClient {
            val context = pki.context(role = TlsRole.Client) { applicationProtocols = listOf(HTTP_1_1) }
            return HttpClient(Java) {
                engine {
                    protocolVersion = JdkHttpClient.Version.HTTP_1_1
                    config {
                        sslContext(context.sslContext)
                        sslParameters(context.parameters(LOOPBACK))
                    }
                }
            }
        }
    }
}
