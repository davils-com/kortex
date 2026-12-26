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
import com.davils.kortex.core.ServiceBuilder
import com.davils.kortex.fixture.pki.TestPki
import com.davils.kortex.fixture.pki.meshClient
import com.davils.kortex.fixture.pki.meshServer
import com.davils.kortex.network.server.fixture.ACCOUNT_PATH
import com.davils.kortex.network.server.fixture.ACCOUNT_USER
import com.davils.kortex.network.server.fixture.CALLER_HEADER
import com.davils.kortex.network.server.fixture.Contexts
import com.davils.kortex.network.server.fixture.LOOPBACK
import com.davils.kortex.network.server.fixture.NOBODY
import com.davils.kortex.network.server.fixture.PEER_HEADER
import com.davils.kortex.network.server.fixture.accounts
import com.davils.kortex.network.server.fixture.guarded
import com.davils.kortex.network.server.fixture.meshClientOf
import com.davils.kortex.network.server.fixture.publicContext
import com.davils.kortex.network.server.fixture.rivals
import com.davils.kortex.network.server.fixture.trustingClient
import com.davils.kortex.testing.withTestService
import io.kotest.assertions.throwables.shouldThrowAny
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.ktor.client.HttpClient
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpStatusCode

private const val SERVICE: String = "payments"
private const val CALLER: String = "orders"
private const val STRANGER: String = "billing"

private suspend fun contextsOf(pki: TestPki): Contexts =
    Contexts(open = publicContext(pki), mesh = pki.meshServer(SERVICE), caller = pki.idOf(CALLER).text)

private fun ServiceBuilder.serve(contexts: Contexts, exposures: Set<Exposure>) {
    kaddon {
        install(Server) {
            http {
                host = LOOPBACK
                port = Port(0)
                tls = contexts.open
            }
            mesh {
                host = LOOPBACK
                port = Port(0)
                tls = contexts.mesh
            }
        }
        install(accounts(exposures))
        install(guarded(contexts.caller))
    }
}

private suspend fun accountOf(client: HttpClient, port: Int, token: String?): HttpResponse =
    client.get("https://$LOOPBACK:$port$ACCOUNT_PATH") { token?.let { found -> bearerAuth(found) } }

class CallAuthorizersIntegrationTest : FunSpec({
    val everywhere = setOf(Exposure.Public, Exposure.Mesh)

    context("the credential of a user") {
        test("is checked on the public listener, where no peer is known") {
            val pki = TestPki.create()
            val contexts = contextsOf(pki)
            withTestService(name = SERVICE, configure = { serve(contexts, everywhere) }) { tested ->
                val port = checkNotNull(checkNotNull(tested.addon(Server)).httpPort)
                trustingClient(pki).use { browser ->
                    val served = accountOf(client = browser, port = port, token = ACCOUNT_USER)
                    served.status shouldBe HttpStatusCode.OK
                    served.headers[CALLER_HEADER] shouldBe ACCOUNT_USER
                    served.headers[PEER_HEADER] shouldBe NOBODY
                    accountOf(client = browser, port = port, token = null).status shouldBe HttpStatusCode.Unauthorized
                    val refused = accountOf(client = browser, port = port, token = STRANGER)
                    refused.status shouldBe HttpStatusCode.Unauthorized
                }
            }
        }

        test("is checked on the mesh next to the service that sends it, whose access policy still applies") {
            val pki = TestPki.create()
            val contexts = contextsOf(pki)
            withTestService(name = SERVICE, configure = { serve(contexts, everywhere) }) { tested ->
                val port = checkNotNull(checkNotNull(tested.addon(Server)).meshPort)
                meshClientOf(pki.meshClient(service = CALLER, peer = SERVICE)).use { client ->
                    val served = accountOf(client = client, port = port, token = ACCOUNT_USER)
                    served.status shouldBe HttpStatusCode.OK
                    served.headers[CALLER_HEADER] shouldBe ACCOUNT_USER
                    served.headers[PEER_HEADER] shouldBe pki.idOf(CALLER).text
                    accountOf(client = client, port = port, token = null).status shouldBe HttpStatusCode.Unauthorized
                }
                meshClientOf(pki.meshClient(service = STRANGER, peer = SERVICE)).use { client ->
                    val refused = accountOf(client = client, port = port, token = ACCOUNT_USER)
                    refused.status shouldBe HttpStatusCode.Forbidden
                }
            }
        }

        test("is denied on a listener its authorizer does not serve") {
            val pki = TestPki.create()
            val contexts = contextsOf(pki)
            withTestService(name = SERVICE, configure = { serve(contexts, setOf(Exposure.Mesh)) }) { tested ->
                val port = checkNotNull(checkNotNull(tested.addon(Server)).httpPort)
                trustingClient(pki).use { browser ->
                    val refused = accountOf(client = browser, port = port, token = ACCOUNT_USER)
                    refused.status shouldBe HttpStatusCode.Unauthorized
                }
            }
        }
    }

    context("two authorizers for one scheme") {
        test("refuse the start") {
            val pki = TestPki.create()
            val contexts = contextsOf(pki)
            shouldThrowAny {
                withTestService(name = SERVICE, configure = {
                    serve(contexts, everywhere)
                    kaddon { install(rivals()) }
                }) { }
            }
        }
    }
})
