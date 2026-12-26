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

package com.davils.kortex.addon.authguard.fixture

import com.davils.kaddon.core.addon.Addon
import com.davils.kaddon.core.addon.Unconfigured
import com.davils.kaddon.core.addon.UnconfiguredBuilder
import com.davils.kaddon.core.addon.createAddon
import com.davils.kapi.runtime.server.operation.CredentialSource
import com.davils.kapi.runtime.server.operation.Operation
import com.davils.kapi.runtime.server.operation.Routes
import com.davils.kapi.runtime.server.operation.SchemeUse
import com.davils.kapi.runtime.server.reply.reply
import com.davils.kollect.core.health.HealthStatus
import com.davils.konnect.core.port.Port
import com.davils.kortex.addon.authguard.AuthCaller
import com.davils.kortex.addon.authguard.AuthGuard
import com.davils.kortex.addon.authguard.AuthGuardBuilder
import com.davils.kortex.addon.authguard.AuthGuardEvent
import com.davils.kortex.addon.authguard.AuthGuardSession
import com.davils.kortex.addon.authguard.api.server.AgentsChangeRoutes
import com.davils.kortex.addon.authguard.api.server.AgentsPermissionRoutes
import com.davils.kortex.addon.authguard.api.server.AgentsTenantRoutes
import com.davils.kortex.addon.authguard.api.server.AgentsTokenRoutes
import com.davils.kortex.addon.authguard.permission.AttributeKind
import com.davils.kortex.core.Service
import com.davils.kortex.fixture.ServiceWitness
import com.davils.kortex.fixture.pki.TestPki
import com.davils.kortex.fixture.pki.meshClient
import com.davils.kortex.fixture.pki.meshServer
import com.davils.kortex.network.client.Clients
import com.davils.kortex.network.server.Exposure
import com.davils.kortex.network.server.RouteContribution
import com.davils.kortex.network.server.Server
import com.davils.kortex.testing.withTestService
import com.davils.krypt.tls.TlsRole
import io.ktor.client.HttpClient
import io.ktor.client.engine.java.Java
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.time.Duration.Companion.milliseconds
import com.davils.kortex.network.server.Routes as RoutePoint
import java.net.http.HttpClient as JdkHttpClient

private const val LOOPBACK: String = "127.0.0.1"
private const val HTTP_1_1: String = "http/1.1"
private const val DONE: Int = 204
private const val READ: String = "orders.read"
private val demanded: List<String> = listOf(READ, "orders.cancel", "orders.close", "orders.typo")

internal class GuardBench private constructor(
    val issuer: Issuer,
    val service: Service,
    private val client: HttpClient,
    private val port: Int,
    private val callers: List<AuthCaller>,
    private val witness: ServiceWitness,
) {
    val guard: AuthGuardSession = checkNotNull(service.addon(AuthGuard))
    val last: AuthCaller get() = callers.last()

    suspend fun health(): HealthStatus = witness.health("auth_guard").status

    fun events(): MutableCollection<AuthGuardEvent> {
        val seen = ConcurrentLinkedQueue<AuthGuardEvent>()
        val topic = service.host.events[AuthGuardEvent.TOPIC]
        topic.consume(name = "bench") { handle { envelope -> seen += envelope.payload } }
        return seen
    }

    suspend fun call(token: String?, permission: String = READ): Int {
        val response = client.get("https://$LOOPBACK:$port/$permission") { token?.let { found -> bearerAuth(found) } }
        return response.status.value
    }

    suspend fun challenge(token: String, permission: String): String {
        val response = client.get("https://$LOOPBACK:$port/$permission") { bearerAuth(token) }
        return response.headers["WWW-Authenticate"].orEmpty()
    }

    companion object {
        suspend fun open(
            configure: AuthGuardBuilder.() -> Unit = {},
            work: suspend (AuthGuardSession) -> Unit = {},
            prepare: (Issuer) -> Unit = {},
            block: suspend (GuardBench) -> Unit,
        ) {
            val pki = TestPki.create()
            val issuer = Issuer.create()
            prepare(issuer)
            serveIssuer(pki, issuer) { issuerPort ->
                val callers = mutableListOf<AuthCaller>()
                val open = pki.context(TlsRole.Server, pki.server(LOOPBACK)) { applicationProtocols = listOf(HTTP_1_1) }
                val witness = ServiceWitness()
                val calling = pki.meshClient(service = Issuer.AGENT, peer = Issuer.NAME)
                withTestService(name = Issuer.AGENT, configure = {
                    kaddon {
                        install(Clients) {
                            tls = calling
                            target(Issuer.NAME) { mesh(host = LOOPBACK, port = Port(issuerPort)) }
                        }
                        install(Server) {
                            http {
                                host = LOOPBACK
                                port = Port(0)
                                tls = open
                            }
                        }
                        install(AuthGuard) {
                            updateTime = 100.milliseconds
                            permissions {
                                scope("orders.read")
                                permission("orders.cancel") {
                                    resource = "order"
                                    attribute("amount", AttributeKind.Number)
                                }
                                permission("orders.close") { isCritical = true }
                            }
                            configure()
                        }
                        install(orders(callers, work))
                        witness.installIn(this)
                    }
                }) { service ->
                    val port = checkNotNull(checkNotNull(service.addon(Server)).httpPort)
                    clientOf(pki).use { client ->
                        val bench = GuardBench(
                            issuer = issuer,
                            service = service,
                            client = client,
                            port = port,
                            callers = callers,
                            witness = witness,
                        )
                        block(bench)
                    }
                }
            }
        }

        private suspend fun serveIssuer(pki: TestPki, issuer: Issuer, block: suspend (Int) -> Unit) {
            val mesh = pki.meshServer(Issuer.NAME)
            val open = pki.context(TlsRole.Server, pki.server(LOOPBACK)) { applicationProtocols = listOf(HTTP_1_1) }
            withTestService(name = Issuer.NAME, configure = {
                kaddon {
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
                    install(told(issuer))
                }
            }) { service -> block(checkNotNull(checkNotNull(service.addon(Server)).meshPort)) }
        }

        private fun told(issuer: Issuer): Addon<UnconfiguredBuilder, Unconfigured, String> =
            createAddon(id = "com.acme.issuer") {
                val routes = listOf(
                    AgentsChangeRoutes(issuer),
                    AgentsPermissionRoutes(issuer),
                    AgentsTenantRoutes(issuer),
                    AgentsTokenRoutes(issuer),
                )
                extend(RoutePoint, RouteContribution(setOf(Exposure.Mesh), routes))
                start { Issuer.NAME }
            }

        private fun orders(
            callers: MutableList<AuthCaller>,
            work: suspend (AuthGuardSession) -> Unit,
        ): Addon<UnconfiguredBuilder, Unconfigured, String> = createAddon(id = "com.acme.orders") {
            val guard = requires(AuthGuard)
            val handler: suspend () -> Unit = {
                val session = guard.get()
                session.caller()?.let(callers::add)
                work(session)
            }
            val listed = demanded.map { name -> operationOf(name, handler) }
            val routes = object : Routes {
                override val operations: List<Operation> = listed
            }
            extend(RoutePoint, RouteContribution(setOf(Exposure.Public), listOf(routes)))
            start { READ }
        }

        private fun operationOf(name: String, handler: suspend () -> Unit): Operation {
            val use = SchemeUse(scheme = "auth", source = CredentialSource.Bearer, scopes = setOf(name))
            val security = listOf(listOf(use))
            return Operation(name = "call-$name", method = "GET", path = "/$name", security = security) {
                handler()
                reply(DONE) { }
            }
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
