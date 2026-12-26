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

package com.davils.kortex.network.client

import com.davils.kaddon.core.addon.Addon
import com.davils.kaddon.core.addon.Unconfigured
import com.davils.kaddon.core.addon.UnconfiguredBuilder
import com.davils.kaddon.core.addon.createAddon
import com.davils.kapi.runtime.client.call.Call
import com.davils.kapi.runtime.client.call.CredentialPlacement
import com.davils.kapi.runtime.client.call.Exchange
import com.davils.kapi.runtime.client.call.SecurityUse
import com.davils.kapi.runtime.client.call.apiCall
import com.davils.kapi.runtime.client.redirect.redirectPolicy
import com.davils.kapi.runtime.client.stream.events
import com.davils.kapi.runtime.client.stream.reconnection
import com.davils.kapi.runtime.core.security.RefreshingTokenSource
import com.davils.kapi.runtime.core.security.Secret
import com.davils.kapi.runtime.core.security.credentials
import com.davils.kheck.core.sink.custom.sink
import com.davils.kore.kheck.LogLevel
import com.davils.kortex.core.logging.Logging
import com.davils.kortex.fixture.pki.TestPki
import com.davils.kortex.fixture.pki.meshClient
import com.davils.kortex.network.client.fixture.ECHO_PATH
import com.davils.kortex.network.client.fixture.LOOPBACK
import com.davils.kortex.network.client.fixture.SilentHost
import com.davils.kortex.network.client.fixture.echo
import com.davils.kortex.network.server.Exposure
import com.davils.kortex.network.server.RouteContribution
import com.davils.kortex.network.server.Routes
import com.davils.kortex.network.server.Server
import com.davils.kortex.network.server.fixture.MemorySink
import com.davils.kortex.network.server.fixture.ipcAddress
import com.davils.kortex.testing.withTestService
import io.kotest.assertions.nondeterministic.eventually
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeInstanceOf
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respond
import io.ktor.server.response.respondRedirect
import io.ktor.server.routing.get
import kotlinx.coroutines.flow.collect
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val PAYMENTS: String = "payments"
private const val MOVED_PATH: String = "/moved"
private const val LOCKED_PATH: String = "/locked"
private const val BEARER: String = "bearer"
private const val PRESENTED: String = "synthetic-token"
private val patience = 5.seconds

private fun moving(): Addon<UnconfiguredBuilder, Unconfigured, String> = createAddon(id = "com.acme.moving") {
    val contribution = RouteContribution(setOf(Exposure.Ipc)) {
        get(MOVED_PATH) { call.respondRedirect(ECHO_PATH) }
        get(LOCKED_PATH) { call.respond(HttpStatusCode.Unauthorized) }
    }
    extend(Routes, contribution)
    start { MOVED_PATH }
}

private fun expiring(): RefreshingTokenSource = object : RefreshingTokenSource {
    override suspend fun token(): Secret = Secret(PRESENTED)

    override suspend fun refresh(rejected: Secret?): Boolean = false
}

private fun callOf(path: String): Call = apiCall(operation = "echo", method = "GET") {
    path(path)
    if (path == LOCKED_PATH) security(listOf(SecurityUse(BEARER, CredentialPlacement.Bearer)))
}

private suspend fun withLogged(
    written: MemorySink,
    configure: ClientsBuilder.() -> Unit,
    block: suspend (ServiceClients) -> Unit,
) {
    withTestService(configure = {
        kaddon {
            install(Logging) {
                kheck {
                    level = LogLevel.Debug
                    sink("memory", written)
                }
            }
            install(Clients) { configure() }
        }
    }) { tested -> block(checkNotNull(tested.addon(Clients))) }
}

private suspend fun withUnreachable(written: MemorySink, block: suspend (ServiceClients) -> Unit) {
    val gone = SilentHost().use(SilentHost::port)
    val credentials = TestPki.create().meshClient(service = "orders", peer = PAYMENTS)
    withLogged(written, {
        tls = credentials
        target(PAYMENTS) { mesh(host = LOOPBACK, port = gone) }
    }, block)
}

private suspend fun withLocal(written: MemorySink, block: suspend (ServiceClients) -> Unit) {
    val address = ipcAddress()
    withTestService(name = PAYMENTS, configure = {
        kaddon {
            install(Server) { ipc { this.address = address } }
            install(echo(PAYMENTS))
            install(moving())
        }
    }) { _ -> withLogged(written, { target(PAYMENTS) { ipc(address) } }, block) }
}

private suspend fun MemorySink.awaitNamed(message: String) {
    eventually(patience) {
        val found = records.filter { record -> message in record }
        found.any { record -> PAYMENTS in record && "echo" in record } shouldBe true
    }
}

class ClientLogsIntegrationTest : FunSpec({
    context("the log of the clients") {
        test("names the service and the operation of a call that is repeated") {
            val written = MemorySink()
            withUnreachable(written) { clients ->
                val exchange = clients.api(PAYMENTS).execute(callOf(ECHO_PATH))
                exchange.shouldBeInstanceOf<Exchange.Failed>()
                written.awaitNamed("A call is repeated")
            }
        }

        test("names the service and the operation of a stream that is opened again") {
            val written = MemorySink()
            withUnreachable(written) { clients ->
                val once = reconnection {
                    maxReconnects = 1
                    delay = 1.milliseconds
                }
                val api = clients.api(PAYMENTS)
                api.events(callOf(ECHO_PATH), once).collect()
                written.awaitNamed("A stream is opened again")
            }
        }

        test("names the service and the operation of a call that follows a redirect") {
            val written = MemorySink()
            withLocal(written) { clients ->
                val api = clients.api(PAYMENTS) { redirects = redirectPolicy() }
                val answered = api.execute(callOf(MOVED_PATH)).shouldBeInstanceOf<Exchange.Answered>()
                answered.status shouldBe HttpStatusCode.OK.value
                written.awaitNamed("A call follows a redirect")
            }
        }

        test("warns once, without the token, when the credentials of a call cannot be refreshed") {
            val written = MemorySink()
            withLocal(written) { clients ->
                val api = clients.api(PAYMENTS) {
                    credentials = credentials { scheme(BEARER, expiring()) }
                    redirects = redirectPolicy()
                }
                repeat(times = 2) {
                    val refused = api.execute(callOf(LOCKED_PATH)).shouldBeInstanceOf<Exchange.Answered>()
                    refused.status shouldBe HttpStatusCode.Unauthorized.value
                }
                api.execute(callOf(MOVED_PATH)).shouldBeInstanceOf<Exchange.Answered>()
                written.awaitNamed("A call follows a redirect")
                val refreshed = written.records.filter { record -> "could not be refreshed" in record }
                refreshed.size shouldBe 1
                refreshed.single() shouldNotContain PRESENTED
            }
        }
    }
})
