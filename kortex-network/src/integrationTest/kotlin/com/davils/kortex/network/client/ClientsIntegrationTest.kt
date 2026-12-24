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

import com.davils.kapi.runtime.client.call.Call
import com.davils.kapi.runtime.client.call.CallFailure
import com.davils.kapi.runtime.client.call.Exchange
import com.davils.kapi.runtime.client.call.Timeout
import com.davils.kapi.runtime.client.call.apiCall
import com.davils.konnect.core.port.Port
import com.davils.konnect.ipc.core.address.IpcAddress
import com.davils.kortex.core.deadline.CallDeadline
import com.davils.kortex.core.trace.TraceContext
import com.davils.kortex.fixture.pki.TestPki
import com.davils.kortex.fixture.pki.meshClient
import com.davils.kortex.fixture.pki.meshServer
import com.davils.kortex.network.client.fixture.BOUNDED
import com.davils.kortex.network.client.fixture.ECHO_PATH
import com.davils.kortex.network.client.fixture.LOOPBACK
import com.davils.kortex.network.client.fixture.NO_DEADLINE
import com.davils.kortex.network.client.fixture.NO_TRACE
import com.davils.kortex.network.client.fixture.SEPARATOR
import com.davils.kortex.network.client.fixture.SilentHost
import com.davils.kortex.network.client.fixture.echo
import com.davils.kortex.network.client.fixture.ipcAddress
import com.davils.kortex.network.server.Exposure
import com.davils.kortex.network.server.Server
import com.davils.kortex.testing.withTestService
import com.davils.krypt.tls.TlsContext
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.IOException
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val PAYMENTS: String = "payments"
private const val ORDERS: String = "orders"
private const val CALLS: Int = 4
private const val DEAD: Int = 2
private const val DRAWN: Int = 40
private const val ECHO_URL: String = "https://$PAYMENTS$ECHO_PATH"

private suspend fun <R> withPayments(tls: TlsContext, block: suspend (meshPort: Port, address: IpcAddress) -> R): R {
    val address = ipcAddress()
    return withTestService(name = PAYMENTS, configure = {
        kaddon {
            install(Server) {
                mesh {
                    host = LOOPBACK
                    port = Port(0)
                    this.tls = tls
                }
                ipc { this.address = address }
            }
            install(echo(PAYMENTS))
        }
    }) { tested ->
        val port = checkNotNull(checkNotNull(tested.addon(Server)).meshPort)
        block(Port(port), address)
    }
}

private suspend fun <R> withOrders(configure: ClientsBuilder.() -> Unit, block: suspend (ServiceClients) -> R): R =
    withTestService(name = ORDERS, configure = { kaddon { install(Clients) { configure() } } }) { tested ->
        block(checkNotNull(tested.addon(Clients)))
    }

private fun fieldsOf(text: String): List<String> = text.split(SEPARATOR)

private suspend fun ServiceClients.echoed(): List<String> {
    val response = http(PAYMENTS).get(ECHO_URL)
    return fieldsOf(response.bodyAsText())
}

private suspend fun ServiceClients.refusedOverHttp() {
    val client = http(PAYMENTS)
    shouldThrow<IOException> { client.get(ECHO_URL) }
}

private fun echoCall(): Call = apiCall(operation = "echo", method = "GET") { path(ECHO_PATH) }

class ClientsIntegrationTest : FunSpec({
    context("a call on the mesh") {
        test("reaches the other service with mutual TLS") {
            val pki = TestPki.create()
            withPayments(pki.meshServer(PAYMENTS)) { meshPort, _ ->
                val tls = pki.meshClient(service = ORDERS, peer = PAYMENTS)
                withOrders({
                    this.tls = tls
                    target(PAYMENTS) { mesh(host = LOOPBACK, port = meshPort) }
                }) { clients ->
                    clients.echoed() shouldBe listOf(PAYMENTS, Exposure.Mesh.name, NO_TRACE, NO_DEADLINE)
                }
            }
        }

        test("sends the trace and the deadline of the caller along through kapi") {
            val pki = TestPki.create()
            withPayments(pki.meshServer(PAYMENTS)) { meshPort, _ ->
                val tls = pki.meshClient(service = ORDERS, peer = PAYMENTS)
                withOrders({
                    this.tls = tls
                    target(PAYMENTS) { mesh(host = LOOPBACK, port = meshPort) }
                }) { clients ->
                    val trace = TraceContext.root()
                    val exchange = withContext(trace + CallDeadline.after(30.seconds)) {
                        clients.api(PAYMENTS).execute(echoCall())
                    }
                    val answered = exchange.shouldBeInstanceOf<Exchange.Answered>()
                    val fields = fieldsOf(answered.content.toByteArray().decodeToString())
                    fields shouldBe listOf(PAYMENTS, Exposure.Mesh.name, trace.traceId, BOUNDED)
                }
            }
        }

        test("leaves an endpoint that accepts the connection but never answers, and counts it as failed") {
            val pki = TestPki.create()
            withPayments(pki.meshServer(PAYMENTS)) { meshPort, _ ->
                SilentHost().use { silent ->
                    val credentials = pki.meshClient(service = ORDERS, peer = PAYMENTS)
                    withOrders({
                        tls = credentials
                        timeouts {
                            connect = 200.milliseconds
                            answer = 400.milliseconds
                        }
                        ejectionFailures = 1
                        balancing = Balancing.RoundRobin
                        target(PAYMENTS) {
                            mesh(host = LOOPBACK, port = silent.port)
                            mesh(host = LOOPBACK, port = meshPort)
                        }
                    }) { clients ->
                        val api = clients.api(PAYMENTS)
                        repeat(CALLS) { api.execute(echoCall()).shouldBeInstanceOf<Exchange.Answered>() }
                        repeat(CALLS) { clients.echoed().first() shouldBe PAYMENTS }
                    }
                }
            }
        }

        test("is repeated on an endpoint it did not try yet, however the dead ones are drawn") {
            val pki = TestPki.create()
            withPayments(pki.meshServer(PAYMENTS)) { meshPort, _ ->
                val dead = List(DEAD) { SilentHost().use(SilentHost::port) }
                val credentials = pki.meshClient(service = ORDERS, peer = PAYMENTS)
                withOrders({
                    tls = credentials
                    ejectionFailures = ClientsBuilder.MAX_FAILURES
                    resilience { minRetriesPerSecond = ResilienceBuilder.MAX_RETRIES_PER_SECOND }
                    target(PAYMENTS) {
                        dead.forEach { port -> mesh(host = LOOPBACK, port = port) }
                        mesh(host = LOOPBACK, port = meshPort)
                    }
                }) { clients ->
                    val api = clients.api(PAYMENTS)
                    val exchanges = coroutineScope {
                        List(DRAWN) { async { api.execute(echoCall()) } }.awaitAll()
                    }
                    exchanges.count { exchange -> exchange is Exchange.Answered } shouldBe DRAWN
                }
            }
        }

        test("ends when no endpoint begins its answer in time, sooner when the call asks for it") {
            val pki = TestPki.create()
            SilentHost().use { silent ->
                val credentials = pki.meshClient(service = ORDERS, peer = PAYMENTS)
                withOrders({
                    tls = credentials
                    timeouts {
                        connect = 1.minutes
                        answer = 1.minutes
                    }
                    target(PAYMENTS) { mesh(host = LOOPBACK, port = silent.port) }
                }) { clients ->
                    val api = clients.api(PAYMENTS) {
                        isDefaultResilience = false
                        timeout = Timeout(socket = 100.milliseconds)
                    }
                    val exchange = withTimeout(30.seconds) { api.execute(echoCall()) }
                    exchange.shouldBeInstanceOf<Exchange.Failed>().failure shouldBe CallFailure.TimedOut
                }
            }
        }

        test("refuses a server outside the trust of the client") {
            val pki = TestPki.create()
            val foreign = TestPki.create(trustDomain = "foreign.test")
            withPayments(foreign.meshServer(PAYMENTS)) { meshPort, _ ->
                val tls = pki.meshClient(service = ORDERS, peer = PAYMENTS)
                withOrders({
                    this.tls = tls
                    target(PAYMENTS) { mesh(host = LOOPBACK, port = meshPort) }
                }) { clients ->
                    clients.refusedOverHttp()
                    val client = clients.api(PAYMENTS) { isDefaultResilience = false }
                    client.execute(echoCall()).shouldBeInstanceOf<Exchange.Failed>()
                }
            }
        }

        test("is refused by a server when the client has no certificate of the mesh") {
            val pki = TestPki.create()
            val stranger = TestPki.create()
            withPayments(pki.meshServer(PAYMENTS)) { meshPort, _ ->
                val tls = stranger.meshClient(service = ORDERS, peer = PAYMENTS)
                withOrders({
                    this.tls = tls
                    target(PAYMENTS) { mesh(host = LOOPBACK, port = meshPort) }
                }) { clients ->
                    clients.refusedOverHttp()
                }
            }
        }
    }

    context("a call to a service on the same host") {
        test("takes IPC when it is preferred") {
            val pki = TestPki.create()
            withPayments(pki.meshServer(PAYMENTS)) { meshPort, address ->
                val tls = pki.meshClient(service = ORDERS, peer = PAYMENTS)
                withOrders({
                    this.tls = tls
                    target(PAYMENTS) {
                        mesh(host = LOOPBACK, port = meshPort)
                        ipc(address)
                    }
                }) { clients ->
                    clients.echoed().take(2) shouldBe listOf(PAYMENTS, Exposure.Ipc.name)
                }
            }
        }

        test("takes the mesh when IPC is not preferred") {
            val pki = TestPki.create()
            withPayments(pki.meshServer(PAYMENTS)) { meshPort, _ ->
                val tls = pki.meshClient(service = ORDERS, peer = PAYMENTS)
                withOrders({
                    this.tls = tls
                    isIpcPreferred = false
                    balancing = Balancing.RoundRobin
                    target(PAYMENTS) { mesh(host = LOOPBACK, port = meshPort) }
                }) { clients ->
                    clients.echoed().take(2) shouldBe listOf(PAYMENTS, Exposure.Mesh.name)
                }
            }
        }

        test("needs no TLS when every endpoint is local") {
            val pki = TestPki.create()
            withPayments(pki.meshServer(PAYMENTS)) { _, address ->
                withOrders({ target(PAYMENTS) { ipc(address) } }) { clients ->
                    clients.echoed().take(2) shouldBe listOf(PAYMENTS, Exposure.Ipc.name)
                }
            }
        }
    }
})
