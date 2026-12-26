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
import com.davils.kapi.runtime.client.ApiClient
import com.davils.kapi.runtime.client.call.Call
import com.davils.kapi.runtime.client.call.CallFailure
import com.davils.kapi.runtime.client.call.Exchange
import com.davils.kapi.runtime.client.call.Timeout
import com.davils.kapi.runtime.client.call.apiCall
import com.davils.konnect.core.port.Port
import com.davils.konnect.ipc.core.address.IpcAddress
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.core.Rejection
import com.davils.kortex.core.deadline.CallDeadline
import com.davils.kortex.core.trace.TraceContext
import com.davils.kortex.fixture.configuration.MemoryMaterials
import com.davils.kortex.fixture.pki.TestPki
import com.davils.kortex.fixture.pki.meshClient
import com.davils.kortex.fixture.pki.meshServer
import com.davils.kortex.network.client.fixture.BOUNDED
import com.davils.kortex.network.client.fixture.ECHO_PATH
import com.davils.kortex.network.client.fixture.LOOPBACK
import com.davils.kortex.network.client.fixture.NO_DEADLINE
import com.davils.kortex.network.client.fixture.NO_TRACE
import com.davils.kortex.network.client.fixture.Relay
import com.davils.kortex.network.client.fixture.SEPARATOR
import com.davils.kortex.network.client.fixture.SERIAL_PATH
import com.davils.kortex.network.client.fixture.SilentHost
import com.davils.kortex.network.client.fixture.TAKEN_PATH
import com.davils.kortex.network.client.fixture.echo
import com.davils.kortex.network.client.fixture.ipcAddress
import com.davils.kortex.network.client.fixture.refusing
import com.davils.kortex.network.client.fixture.withProxyOfTheProcess
import com.davils.kortex.network.server.Exposure
import com.davils.kortex.network.server.Server
import com.davils.kortex.network.server.fixture.H2
import com.davils.kortex.network.server.fixture.HTTP_1_1
import com.davils.kortex.testing.withTestService
import com.davils.krypt.tls.ClientAuthentication
import com.davils.krypt.tls.TlsContext
import com.davils.krypt.tls.TlsRole
import com.davils.krypt.tls.peer.Authorization
import com.davils.krypt.tls.peer.PeerAuthorizer
import com.davils.krypt.tls.peer.SpiffeAuthorizer
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.content.ChannelWriterContent
import io.ktor.http.content.OutgoingContent
import io.ktor.utils.io.writeFully
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.IOException
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val PAYMENTS: String = "payments"
private const val ORDERS: String = "orders"
private const val REPORTS: String = "reports"
private const val ALIAS: String = "bookings"
private const val CALLS: Int = 4
private const val DEAD: Int = 2
private const val DRAWN: Int = 40
private const val OK: Int = 200
private const val PARTS: Int = 6
private const val PART: Int = 1_024
private const val TAKEN_URL: String = "https://$PAYMENTS$TAKEN_PATH"
private const val ECHO_URL: String = "https://$PAYMENTS$ECHO_PATH"

private suspend fun <R> withPayments(
    tls: TlsContext,
    host: String = LOOPBACK,
    routes: Addon<UnconfiguredBuilder, Unconfigured, *> = echo(PAYMENTS),
    block: suspend (meshPort: Port, address: IpcAddress) -> R,
): R {
    val address = ipcAddress()
    return withTestService(name = PAYMENTS, configure = {
        kaddon {
            install(Server) {
                mesh {
                    this.host = host
                    port = Port(0)
                    this.tls = tls
                }
                ipc { this.address = address }
            }
            install(routes)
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

private suspend fun TestPki.trustingClient(service: String): TlsContext =
    context(role = TlsRole.Client, identity = svid(service)) {
        isHostnameVerified = false
        authorizer = SpiffeAuthorizer.trustDomains(bundles, trustDomain)
        applicationProtocols = listOf(H2, HTTP_1_1)
    }

private fun fieldsOf(text: String): List<String> = text.split(SEPARATOR)

private suspend fun ServiceClients.echoed(): List<String> {
    val response = http(PAYMENTS).get(ECHO_URL)
    return fieldsOf(response.bodyAsText())
}

private suspend fun ServiceClients.serial(): String {
    val response = http(PAYMENTS).get("https://$PAYMENTS$SERIAL_PATH")
    return response.bodyAsText()
}

private fun serialOf(tls: TlsContext): String {
    val identity = tls.keyManager.identities.first()
    return identity.certificate.serialNumber.toString()
}

private suspend fun ServiceClients.refusedOverHttp() {
    val client = http(PAYMENTS)
    shouldThrow<IOException> { client.get(ECHO_URL) }
}

private fun uploadOf(parts: Int, isEnding: Boolean = true): OutgoingContent = ChannelWriterContent(
    body = {
        repeat(parts) {
            writeFully(ByteArray(PART))
            flush()
            delay(200.milliseconds)
        }
        if (!isEnding) awaitCancellation()
    },
    contentType = ContentType.Application.OctetStream,
)

private fun echoCall(): Call = apiCall(operation = "echo", method = "GET") { path(ECHO_PATH) }

private suspend fun ApiClient.exposure(): String {
    val answered = execute(echoCall()).shouldBeInstanceOf<Exchange.Answered>()
    val fields = fieldsOf(answered.content.toByteArray().decodeToString())
    return fields[1]
}

@OptIn(ExperimentalAtomicApi::class)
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

        test("reaches an instance over IPv6, from the section clients and from code") {
            val pki = TestPki.create()
            withPayments(pki.meshServer(PAYMENTS), host = "::1") { meshPort, _ ->
                val credentials = pki.meshClient(service = ORDERS, peer = PAYMENTS)
                val target = ClientsTarget(listOf("[::1]:${meshPort.value}"))
                val model = ClientsModel(targetsByService = mapOf(PAYMENTS to target))
                val prepared = ClientsSection.prepare(model, MemoryMaterials().materials())
                val section = checkNotNull(prepared.getOrNull())
                withOrders({
                    section.applyTo(this)
                    tls = credentials
                }) { clients -> clients.echoed().first() shouldBe PAYMENTS }
                withOrders({
                    tls = credentials
                    target(PAYMENTS) { mesh(host = "::1", port = meshPort) }
                }) { clients -> clients.echoed().first() shouldBe PAYMENTS }
            }
        }

        test("uses a new certificate for its next call instead of the connection of the old one") {
            val pki = TestPki.create()
            withPayments(pki.meshServer(PAYMENTS)) { meshPort, _ ->
                val tls = pki.trustingClient(ORDERS)
                withOrders({
                    this.tls = tls
                    target(PAYMENTS) { mesh(host = LOOPBACK, port = meshPort) }
                }) { clients ->
                    clients.serial() shouldBe serialOf(tls)
                    tls.rotate(identities = listOf(pki.svid(ORDERS)))
                    clients.serial() shouldBe serialOf(tls)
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

        test("leaves an endpoint that never answers when the deadlines of all calls are shorter than its time limit") {
            val pki = TestPki.create()
            withPayments(pki.meshServer(PAYMENTS)) { meshPort, _ ->
                SilentHost().use { silent ->
                    val credentials = pki.meshClient(service = ORDERS, peer = PAYMENTS)
                    withOrders({
                        tls = credentials
                        ejectionFailures = 1
                        balancing = Balancing.RoundRobin
                        target(PAYMENTS) {
                            mesh(host = LOOPBACK, port = meshPort)
                            mesh(host = LOOPBACK, port = silent.port)
                        }
                    }) { clients ->
                        val api = clients.api(PAYMENTS) { isDefaultResilience = false }
                        api.execute(echoCall()).shouldBeInstanceOf<Exchange.Answered>()
                        withContext(CallDeadline.after(1.seconds)) {
                            api.execute(echoCall()).shouldBeInstanceOf<Exchange.Failed>()
                        }
                        repeat(CALLS) { api.execute(echoCall()).shouldBeInstanceOf<Exchange.Answered>() }
                    }
                }
            }
        }

        test("sends a body for longer than its time limit for the answer, as long as the body moves") {
            val pki = TestPki.create()
            withPayments(pki.meshServer(PAYMENTS)) { meshPort, _ ->
                SilentHost().use { silent ->
                    val credentials = pki.meshClient(service = ORDERS, peer = PAYMENTS)
                    withOrders({
                        tls = credentials
                        timeouts { answer = 600.milliseconds }
                        ejectionFailures = 1
                        balancing = Balancing.RoundRobin
                        target(PAYMENTS) { mesh(host = LOOPBACK, port = meshPort) }
                    }) { clients ->
                        val steady = clients.http(PAYMENTS).post(TAKEN_URL) { setBody(uploadOf(PARTS)) }
                        steady.bodyAsText() shouldBe (PARTS * PART).toString()
                    }
                    withOrders({
                        tls = credentials
                        timeouts { answer = 600.milliseconds }
                        ejectionFailures = 1
                        balancing = Balancing.RoundRobin
                        target(PAYMENTS) {
                            mesh(host = LOOPBACK, port = meshPort)
                            mesh(host = LOOPBACK, port = silent.port)
                        }
                    }) { clients ->
                        val client = clients.http(PAYMENTS)
                        val stalled = shouldThrow<IOException> {
                            client.post(TAKEN_URL) { setBody(uploadOf(parts = 1, isEnding = false)) }
                        }
                        stalled.message shouldBe "The body of a call to the service $PAYMENTS stopped before its end"
                        shouldThrow<IOException> { client.get(ECHO_URL) }
                        repeat(CALLS) { clients.echoed().first() shouldBe PAYMENTS }
                    }
                }
            }
        }

        test("goes on at once at an instance with room when another refuses it and asks to wait") {
            val pki = TestPki.create()
            listOf(Rejection.Overload, Rejection.Drain).forEach { rejection ->
                val refused = AtomicInt(0)
                withPayments(pki.meshServer(PAYMENTS), routes = refusing(rejection, refused)) { busyPort, _ ->
                    withPayments(pki.meshServer(PAYMENTS)) { meshPort, _ ->
                        val credentials = pki.meshClient(service = ORDERS, peer = PAYMENTS)
                        withOrders({
                            tls = credentials
                            balancing = Balancing.RoundRobin
                            target(PAYMENTS) {
                                mesh(host = LOOPBACK, port = meshPort)
                                mesh(host = LOOPBACK, port = busyPort)
                            }
                        }) { clients ->
                            val api = clients.api(PAYMENTS)
                            val exchanges = withTimeout(10.seconds) { List(CALLS) { api.execute(echoCall()) } }
                            exchanges.forEach { exchange ->
                                exchange.shouldBeInstanceOf<Exchange.Answered>().status shouldBe OK
                            }
                            refused.load() shouldBe 1
                        }
                    }
                }
            }
        }

        test("goes to the instance itself, whatever proxy the process has") {
            val pki = TestPki.create()
            withPayments(pki.meshServer(PAYMENTS)) { meshPort, _ ->
                val credentials = pki.meshClient(service = ORDERS, peer = PAYMENTS)
                SilentHost().use { proxy ->
                    withOrders({
                        tls = credentials
                        timeouts { answer = 2.seconds }
                        target(PAYMENTS) { mesh(host = LOOPBACK, port = meshPort) }
                    }) { clients ->
                        withProxyOfTheProcess(proxy.port) { clients.echoed().first() shouldBe PAYMENTS }
                    }
                }
            }
        }

        test("opens a new connection once the open one went silent without being closed") {
            val pki = TestPki.create()
            withPayments(pki.meshServer(PAYMENTS)) { meshPort, _ ->
                Relay(meshPort).use { relay ->
                    val credentials = pki.meshClient(service = ORDERS, peer = PAYMENTS)
                    withOrders({
                        tls = credentials
                        timeouts { answer = 2.seconds }
                        target(PAYMENTS) { mesh(host = LOOPBACK, port = relay.port) }
                    }) { clients ->
                        val api = clients.api(PAYMENTS)
                        api.execute(echoCall()).shouldBeInstanceOf<Exchange.Answered>()
                        val opened = relay.connections
                        relay.silence()
                        repeat(CALLS) { api.execute(echoCall()).shouldBeInstanceOf<Exchange.Answered>() }
                        relay.connections shouldBe opened + 1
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

        test("never reaches another service that an instance names as its address, within the same trust") {
            val pki = TestPki.create()
            withPayments(pki.meshServer(PAYMENTS)) { meshPort, _ ->
                val credentials = pki.trustingClient(ORDERS)
                withOrders({
                    tls = credentials
                    target(REPORTS) { mesh(host = LOOPBACK, port = meshPort) }
                    target(PAYMENTS) { mesh(host = LOOPBACK, port = meshPort) }
                    target(ALIAS) {
                        identity = PAYMENTS
                        mesh(host = LOOPBACK, port = meshPort)
                    }
                }) { clients ->
                    shouldThrow<IOException> { clients.http(REPORTS).get("https://$REPORTS$ECHO_PATH") }
                    clients.echoed().first() shouldBe PAYMENTS
                    val aliased = clients.http(ALIAS).get("https://$ALIAS$ECHO_PATH")
                    fieldsOf(aliased.bodyAsText()).first() shouldBe PAYMENTS
                }
            }
        }

        test("refuses an instance whose certificate names no service, whatever else its issuer vouches for") {
            val pki = TestPki.create()
            val nameless = pki.context(role = TlsRole.Server, identity = pki.server(LOOPBACK)) {
                clientAuthentication = ClientAuthentication.Required
                authorizer = SpiffeAuthorizer.trustDomains(pki.bundles, pki.trustDomain)
                applicationProtocols = listOf(H2, HTTP_1_1)
            }
            withPayments(nameless) { meshPort, _ ->
                val credentials = pki.context(role = TlsRole.Client, identity = pki.svid(ORDERS)) {
                    isHostnameVerified = false
                    applicationProtocols = listOf(H2, HTTP_1_1)
                    authorizer = PeerAuthorizer { Authorization.Granted }
                }
                withOrders({
                    tls = credentials
                    target(PAYMENTS) { mesh(host = LOOPBACK, port = meshPort) }
                }) { clients -> clients.refusedOverHttp() }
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

        test("never reaches another service whose address an instance names") {
            val pki = TestPki.create()
            withPayments(pki.meshServer(PAYMENTS)) { _, address ->
                withOrders({
                    target(REPORTS) { ipc(address) }
                    target(ALIAS) {
                        identity = PAYMENTS
                        ipc(address)
                    }
                }) { clients ->
                    shouldThrow<IOException> { clients.http(REPORTS).get("https://$REPORTS$ECHO_PATH") }
                    val aliased = clients.http(ALIAS).get("https://$ALIAS$ECHO_PATH")
                    fieldsOf(aliased.bodyAsText()).first() shouldBe PAYMENTS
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

        test("goes over the mesh when the certificates have to prove who calls whom") {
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
                    val proven = clients.overMesh(PAYMENTS)
                    proven.exposure() shouldBe Exposure.Mesh.name
                    clients.api(PAYMENTS).exposure() shouldBe Exposure.Ipc.name
                    clients.overMesh(PAYMENTS).exposure() shouldBe Exposure.Mesh.name
                }
                withOrders({ target(PAYMENTS) { ipc(address) } }) { clients ->
                    val unreachable = clients.overMesh(PAYMENTS) { isDefaultResilience = false }
                    unreachable.execute(echoCall()).shouldBeInstanceOf<Exchange.Failed>()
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
