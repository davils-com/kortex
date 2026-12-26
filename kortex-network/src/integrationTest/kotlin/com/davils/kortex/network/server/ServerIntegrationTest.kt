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
import com.davils.kortex.core.Rejection
import com.davils.kortex.core.criticality.CallCriticality
import com.davils.kortex.core.deadline.CallDeadline
import com.davils.kortex.core.trace.TraceContext
import com.davils.kortex.fixture.pki.TestPki
import com.davils.kortex.fixture.pki.meshClient
import com.davils.kortex.fixture.pki.meshServer
import com.davils.kortex.network.server.fixture.BLOCKED_PATH
import com.davils.kortex.network.server.fixture.BOOTSTRAPPED_PATH
import com.davils.kortex.network.server.fixture.BOUNDED
import com.davils.kortex.network.server.fixture.BROKEN_AUTHORIZER
import com.davils.kortex.network.server.fixture.Gates
import com.davils.kortex.network.server.fixture.HTTP_1_1
import com.davils.kortex.network.server.fixture.LINGERING_PATH
import com.davils.kortex.network.server.fixture.LOOPBACK
import com.davils.kortex.network.server.fixture.NOBODY
import com.davils.kortex.network.server.fixture.SLOW_PATH
import com.davils.kortex.network.server.fixture.SOCKET_PATH
import com.davils.kortex.network.server.fixture.TRACED_PATH
import com.davils.kortex.network.server.fixture.UNBOUNDED
import com.davils.kortex.network.server.fixture.UNTRACED
import com.davils.kortex.network.server.fixture.WEBSOCKET
import com.davils.kortex.network.server.fixture.WHOAMI_PATH
import com.davils.kortex.network.server.fixture.blocked
import com.davils.kortex.network.server.fixture.bootstrapped
import com.davils.kortex.network.server.fixture.failingDatabase
import com.davils.kortex.network.server.fixture.guarded
import com.davils.kortex.network.server.fixture.ipcAddress
import com.davils.kortex.network.server.fixture.ipcClientOf
import com.davils.kortex.network.server.fixture.lingering
import com.davils.kortex.network.server.fixture.meshClientOf
import com.davils.kortex.network.server.fixture.plainClient
import com.davils.kortex.network.server.fixture.publicContext
import com.davils.kortex.network.server.fixture.slow
import com.davils.kortex.network.server.fixture.traced
import com.davils.kortex.network.server.fixture.trustingClient
import com.davils.kortex.network.server.fixture.upgrading
import com.davils.kortex.network.server.fixture.whoami
import com.davils.kortex.network.server.standard.Health
import com.davils.kortex.network.server.standard.Info
import com.davils.kortex.network.server.standard.server
import com.davils.kortex.testing.TestServiceDefaults
import com.davils.kortex.testing.withTestService
import com.davils.krypt.keystore.Identity
import com.davils.krypt.tls.TlsRole
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.string.shouldStartWith
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpProtocolVersion
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private const val READY: String = "/health/ready"
private const val LIVE: String = "/health/live"
private const val STARTUP: String = "/health/startup"
private const val INFO: String = "/info"
private const val METRICS: String = "/metrics"
private const val REQUESTS_FAMILY: String = "kapi.server.requests"
private const val DURATION_FAMILY: String = "kapi.server.request.duration"
private const val STATUS: String = "status"
private const val STATE: String = "vendor=value"
private const val SERVICE: String = "payments"
private const val CALLER: String = "orders"
private const val DEADLINE_MILLIS: String = "5000"
private const val SHORT_DEADLINE: String = "200"
private const val LINGERING_URL: String = "http://kortex$LINGERING_PATH"
private const val IPC_TRACED: String = "http://kortex$TRACED_PATH"
private const val POLL_MILLIS: Int = 20
private const val MAX_POLLS: Int = 250
private const val CRLF: String = "\r\n"

private fun upgradeTo(protocol: String, path: String = LIVE): String = listOf(
    "GET $path HTTP/1.1",
    "Host: $LOOPBACK",
    "Connection: Upgrade, HTTP2-Settings",
    "Upgrade: $protocol",
    "HTTP2-Settings: AAMAAABkAAQAAP__",
    "",
    "",
).joinToString(CRLF)

private fun statusLineOf(pki: TestPki, port: Int, request: String): String {
    val context = pki.context(role = TlsRole.Client) { applicationProtocols = listOf(HTTP_1_1) }
    val factory = context.socketFactory()
    return factory.createSocket(LOOPBACK, port).use { socket ->
        val output = socket.getOutputStream()
        output.write(request.encodeToByteArray())
        val reader = socket.getInputStream().bufferedReader()
        reader.readLine()
    }
}

private fun wholeOf(pki: TestPki, identity: Identity, port: Int): String {
    val context = pki.context(role = TlsRole.Client, identity = identity) {
        applicationProtocols = listOf(HTTP_1_1)
        isHostnameVerified = false
    }
    val factory = context.socketFactory()
    return factory.createSocket(LOOPBACK, port).use { socket ->
        val output = socket.getOutputStream()
        val request = listOf("GET $WHOAMI_PATH HTTP/1.1", "Host: $LOOPBACK", "", "").joinToString(CRLF)
        output.write(request.encodeToByteArray())
        val received = socket.getInputStream().readAllBytes()
        received.decodeToString()
    }
}

private fun jsonOf(text: String): JsonObject = Json.parseToJsonElement(text).jsonObject

private fun statusOf(text: String): String = checkNotNull(jsonOf(text)[STATUS]).jsonPrimitive.content

private fun urlOf(port: Int, path: String): String = "https://$LOOPBACK:$port$path"

private fun shownOf(vararg fields: String): String = fields.joinToString("|")

private suspend fun tracedOf(client: HttpClient, url: String, sent: Map<String, String>): String {
    val response = client.get(url) { sent.forEach { (name, value) -> header(key = name, value = value) } }
    return response.bodyAsText()
}

private const val MAX_RETRY_SECONDS: Int = 3
private const val SHEDDABLE: String = "sheddable"

class ServerIntegrationTest : FunSpec({
    context("a monolith on a public listener with TLS") {
        test("serves the probes, its identity and no meters over h2") {
            val pki = TestPki.create()
            val tls = publicContext(pki)
            withTestService(configure = {
                kaddon {
                    server {
                        http {
                            host = LOOPBACK
                            port = Port(0)
                            this.tls = tls
                        }
                    }
                }
            }) { tested ->
                val port = checkNotNull(checkNotNull(tested.addon(Server)).httpPort)
                trustingClient(pki).use { client ->
                    val ready = client.get(urlOf(port, READY))
                    ready.status shouldBe HttpStatusCode.OK
                    ready.version shouldBe HttpProtocolVersion.HTTP_2_0
                    val body = jsonOf(ready.bodyAsText())
                    checkNotNull(body["serviceId"]).jsonPrimitive.content shouldBe TestServiceDefaults.NAME
                    statusOf(client.get(urlOf(port, LIVE)).bodyAsText()) shouldBe "pass"
                    statusOf(client.get(urlOf(port, STARTUP)).bodyAsText()) shouldBe "pass"
                    val info = jsonOf(client.get(urlOf(port, INFO)).bodyAsText())
                    checkNotNull(info["instance"]).jsonPrimitive.content shouldBe
                        TestServiceDefaults.INSTANCE.toString()
                    client.get(urlOf(port, METRICS)).status shouldBe HttpStatusCode.NotFound
                }
            }
        }

        test("switches no connection to HTTP/2 over TLS whatever a request asks for, but still to a route's protocol") {
            val pki = TestPki.create()
            val tls = publicContext(pki)
            withTestService(configure = {
                kaddon {
                    server {
                        http {
                            host = LOOPBACK
                            port = Port(0)
                            this.tls = tls
                        }
                    }
                    install(upgrading())
                }
            }) { tested ->
                val port = checkNotNull(checkNotNull(tested.addon(Server)).httpPort)
                listOf("h2c", "foo, H2C", WEBSOCKET, "x").forEach { protocol ->
                    val answer = statusLineOf(pki = pki, port = port, request = upgradeTo(protocol))
                    answer shouldStartWith "HTTP/1.1 200"
                }
                val socket = upgradeTo(protocol = WEBSOCKET, path = SOCKET_PATH)
                statusLineOf(pki = pki, port = port, request = socket) shouldStartWith "HTTP/1.1 101"
            }
        }

        test("fails readiness with a failing critical indicator and names it only when detailed") {
            val pki = TestPki.create()
            val tls = publicContext(pki)
            withTestService(configure = {
                kaddon {
                    install(Server) {
                        http {
                            host = LOOPBACK
                            port = Port(0)
                            this.tls = tls
                        }
                    }
                    install(Health) { isDetailed = true }
                    install(failingDatabase())
                }
            }) { tested ->
                val port = checkNotNull(checkNotNull(tested.addon(Server)).httpPort)
                trustingClient(pki).use { client ->
                    val ready = client.get(urlOf(port, READY))
                    ready.status shouldBe HttpStatusCode.ServiceUnavailable
                    val body = ready.bodyAsText()
                    statusOf(body) shouldBe "fail"
                    body shouldContain "database"
                    client.get(urlOf(port, LIVE)).status shouldBe HttpStatusCode.OK
                }
            }
        }
    }

    context("a listener on IPC") {
        test("serves the probes, the identity and the meters") {
            val address = ipcAddress()
            withTestService(configure = { kaddon { server { ipc { this.address = address } } } }) { tested ->
                checkNotNull(tested.addon(Server)).ipcAddress shouldBe address
                ipcClientOf(address).use { client ->
                    statusOf(client.get("http://kortex$READY").bodyAsText()) shouldBe "pass"
                    client.get("http://kortex$INFO").status shouldBe HttpStatusCode.OK
                    val metrics = client.get("http://kortex$METRICS")
                    metrics.status shouldBe HttpStatusCode.OK
                    metrics.bodyAsText() shouldContain "# TYPE"
                }
            }
        }

        test("records every request of the routes in the meters of the service") {
            val address = ipcAddress()
            withTestService(configure = { kaddon { server { ipc { this.address = address } } } }) { tested ->
                val info = ipcClientOf(address).use { client -> client.get("http://kortex$INFO") }
                info.status shouldBe HttpStatusCode.OK
                val snapshot = tested.host.meters.snapshot()
                val families = snapshot.families.map { family -> family.descriptor.name.value }
                families shouldContain REQUESTS_FAMILY
                families shouldContain DURATION_FAMILY
            }
        }
    }

    context("a listener on the mesh") {
        test("serves a peer of the trust domain with mutual TLS and refuses one without a certificate") {
            val pki = TestPki.create()
            val tls = pki.meshServer(SERVICE)
            withTestService(name = SERVICE, configure = {
                kaddon {
                    server {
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
                val peer = pki.meshClient(service = CALLER, peer = SERVICE)
                meshClientOf(peer).use { client ->
                    val ready = client.get(urlOf(port, READY))
                    ready.status shouldBe HttpStatusCode.OK
                    ready.version shouldBe HttpProtocolVersion.HTTP_2_0
                    client.get(urlOf(port, WHOAMI_PATH)).bodyAsText() shouldBe pki.idOf(CALLER).text
                }
                trustingClient(pki).use { client ->
                    shouldThrow<IOException> { client.get(urlOf(port, READY)) }
                }
            }
        }

        test("refuses a caller whose certificate expired and closes its connection").config(timeout = 20.seconds) {
            val pki = TestPki.create()
            val tls = pki.meshServer(SERVICE)
            val identity = pki.svid(CALLER)
            withTestService(name = SERVICE, configure = {
                telemetry {
                    clock = object : Clock {
                        override fun now(): Instant = identity.certificate.notAfter
                    }
                }
                kaddon {
                    server {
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
                val answer = wholeOf(pki, identity, port)
                answer shouldStartWith "HTTP/1.1 401 "
                answer shouldNotContain pki.idOf(CALLER).text
            }
        }

        test("lets a call through only when every authorizer allows its caller, and a failing one denies") {
            val pki = TestPki.create()
            val tls = pki.meshServer(SERVICE)
            withTestService(name = SERVICE, configure = {
                kaddon {
                    server {
                        mesh {
                            host = LOOPBACK
                            port = Port(0)
                            this.tls = tls
                        }
                    }
                    install(whoami())
                    install(guarded(pki.idOf(CALLER).text, pki.idOf(BROKEN_AUTHORIZER).text))
                }
            }) { tested ->
                val port = checkNotNull(checkNotNull(tested.addon(Server)).meshPort)
                meshClientOf(pki.meshClient(service = CALLER, peer = SERVICE)).use { client ->
                    client.get(urlOf(port, WHOAMI_PATH)).bodyAsText() shouldBe pki.idOf(CALLER).text
                }
                meshClientOf(pki.meshClient(service = "billing", peer = SERVICE)).use { client ->
                    client.get(urlOf(port, WHOAMI_PATH)).status shouldBe HttpStatusCode.Forbidden
                }
                meshClientOf(pki.meshClient(service = BROKEN_AUTHORIZER, peer = SERVICE)).use { client ->
                    client.get(urlOf(port, READY)).status shouldBe HttpStatusCode.Forbidden
                }
            }
        }
    }

    context("the bootstrap listener") {
        test("serves only the routes of the bootstrap, over TLS, to a caller without a certificate") {
            val pki = TestPki.create()
            val tls = pki.context(role = TlsRole.Server, identity = pki.server(LOOPBACK))
            withTestService(name = SERVICE, configure = {
                kaddon {
                    install(Server) {
                        bootstrap {
                            host = LOOPBACK
                            port = Port(0)
                            this.tls = tls
                        }
                    }
                    install(whoami())
                    install(bootstrapped())
                }
            }) { tested ->
                val port = checkNotNull(checkNotNull(tested.addon(Server)).bootstrapPort)
                trustingClient(pki).use { client ->
                    client.get(urlOf(port, BOOTSTRAPPED_PATH)).bodyAsText() shouldBe NOBODY
                    client.get(urlOf(port, WHOAMI_PATH)).status shouldBe HttpStatusCode.NotFound
                }
                plainClient().use { client ->
                    shouldThrow<IOException> { client.get("http://$LOOPBACK:$port$BOOTSTRAPPED_PATH") }
                }
            }
        }
    }

    context("the caller of a call") {
        test("is the user of its process over IPC and nobody on a public listener") {
            val address = ipcAddress()
            withTestService(configure = {
                kaddon {
                    install(Server) {
                        ipc { this.address = address }
                        http {
                            host = LOOPBACK
                            port = Port(0)
                            isTlsDisabled = true
                        }
                    }
                    install(whoami())
                }
            }) { tested ->
                ipcClientOf(address).use { client ->
                    client.get("http://kortex$WHOAMI_PATH").bodyAsText() shouldStartWith "ipc:"
                }
                val port = checkNotNull(checkNotNull(tested.addon(Server)).httpPort)
                plainClient().use { client ->
                    client.get("http://$LOOPBACK:$port$WHOAMI_PATH").bodyAsText() shouldBe NOBODY
                }
            }
        }
    }

    context("a listener without TLS") {
        test("serves in plain text") {
            withTestService(configure = {
                kaddon {
                    install(Server) {
                        http {
                            host = LOOPBACK
                            port = Port(0)
                            isTlsDisabled = true
                        }
                    }
                    install(Info)
                }
            }) { tested ->
                val port = checkNotNull(checkNotNull(tested.addon(Server)).httpPort)
                plainClient().use { client ->
                    client.get("http://$LOOPBACK:$port$INFO").status shouldBe HttpStatusCode.OK
                }
            }
        }
    }

    context("the trace and the deadline of a caller") {
        test("reach the routes over IPC") {
            val address = ipcAddress()
            val trace = TraceContext.root()
            withTestService(configure = {
                kaddon {
                    install(Server) { ipc { this.address = address } }
                    install(traced())
                }
            }) { _ ->
                ipcClientOf(address).use { client ->
                    val sent = mapOf(
                        TraceContext.TRACEPARENT to trace.traceparent,
                        TraceContext.TRACESTATE to STATE,
                        CallDeadline.HEADER to DEADLINE_MILLIS,
                    )
                    tracedOf(client = client, url = IPC_TRACED, sent = sent) shouldBe
                        shownOf(trace.traceId, STATE, BOUNDED)
                    tracedOf(client = client, url = IPC_TRACED, sent = emptyMap()) shouldBe
                        shownOf(UNTRACED, "", UNBOUNDED)
                }
            }
        }

        test("carry the criticality a caller on IPC sent, raised at most to critical, and ignore one that names none") {
            val address = ipcAddress()
            withTestService(configure = {
                kaddon {
                    install(Server) { ipc { this.address = address } }
                    install(traced())
                }
            }) { _ ->
                ipcClientOf(address).use { client ->
                    val lowered = mapOf(CallCriticality.HEADER to SHEDDABLE)
                    tracedOf(client = client, url = IPC_TRACED, sent = lowered) shouldBe
                        shownOf(UNTRACED, "", UNBOUNDED, SHEDDABLE)
                    val raised = mapOf(CallCriticality.HEADER to "critical-plus")
                    tracedOf(client = client, url = IPC_TRACED, sent = raised) shouldBe
                        shownOf(UNTRACED, "", UNBOUNDED, "critical")
                    val unknown = mapOf(CallCriticality.HEADER to "urgent")
                    tracedOf(client = client, url = IPC_TRACED, sent = unknown) shouldBe
                        shownOf(UNTRACED, "", UNBOUNDED)
                }
            }
        }

        test("end a call that outlives its deadline with 504, and one whose deadline passed before any work") {
            val address = ipcAddress()
            val gates = Gates()
            withTestService(configure = {
                kaddon {
                    install(Server) { ipc { this.address = address } }
                    install(lingering(gates))
                }
            }) { _ ->
                ipcClientOf(address).use { client ->
                    val late = client.get(LINGERING_URL) { header(key = CallDeadline.HEADER, value = SHORT_DEADLINE) }
                    late.status shouldBe HttpStatusCode.GatewayTimeout
                    gates.entered.isCompleted shouldBe true
                    val gone = client.get(LINGERING_URL) { header(key = CallDeadline.HEADER, value = "0") }
                    gone.status shouldBe HttpStatusCode.GatewayTimeout
                    gone.headers[Rejection.HEADER] shouldBe Rejection.Deadline.token
                    late.headers[Rejection.HEADER] shouldBe null
                    gates.release.complete(Unit)
                    client.get(LINGERING_URL).bodyAsText() shouldBe "late"
                }
            }
        }

        test("keep a trace but no deadline from a public caller and ignore what breaks the format") {
            val trace = TraceContext.root()
            withTestService(configure = {
                kaddon {
                    install(Server) {
                        http {
                            host = LOOPBACK
                            port = Port(0)
                            isTlsDisabled = true
                        }
                    }
                    install(traced())
                }
            }) { tested ->
                val port = checkNotNull(checkNotNull(tested.addon(Server)).httpPort)
                plainClient().use { client ->
                    val url = "http://$LOOPBACK:$port$TRACED_PATH"
                    val sent = mapOf(
                        TraceContext.TRACEPARENT to trace.traceparent,
                        CallDeadline.HEADER to DEADLINE_MILLIS,
                        CallCriticality.HEADER to SHEDDABLE,
                    )
                    tracedOf(client = client, url = url, sent = sent) shouldBe shownOf(trace.traceId, "", UNBOUNDED)
                    val broken = mapOf(TraceContext.TRACEPARENT to "00-broken")
                    tracedOf(client = client, url = url, sent = broken) shouldBe shownOf(UNTRACED, "", UNBOUNDED)
                }
            }
        }

        test("ignore a deadline that breaks the format") {
            val address = ipcAddress()
            withTestService(configure = {
                kaddon {
                    install(Server) { ipc { this.address = address } }
                    install(traced())
                }
            }) { _ ->
                ipcClientOf(address).use { client ->
                    val sent = mapOf(CallDeadline.HEADER to "-1")
                    tracedOf(client = client, url = IPC_TRACED, sent = sent) shouldBe shownOf(UNTRACED, "", UNBOUNDED)
                }
            }
        }
    }

    context("the admission of a listener") {
        test("refuses a call past its limit as overloaded before reading it and still answers the probes") {
            val pki = TestPki.create()
            val tls = publicContext(pki)
            val gates = Gates()
            withTestService(configure = {
                kaddon {
                    server {
                        http {
                            host = LOOPBACK
                            port = Port(0)
                            this.tls = tls
                            admission {
                                algorithm = AdmissionAlgorithm.Fixed
                                initialLimit = 1
                                minLimit = 1
                                maxLimit = 1
                            }
                        }
                    }
                    install(blocked(gates))
                }
            }) { tested ->
                val port = checkNotNull(checkNotNull(tested.addon(Server)).httpPort)
                trustingClient(pki).use { client ->
                    coroutineScope {
                        val pending = async { client.get(urlOf(port, BLOCKED_PATH)) }
                        gates.entered.await()
                        val refused = client.get(urlOf(port, BLOCKED_PATH))
                        refused.status shouldBe HttpStatusCode.ServiceUnavailable
                        refused.headers[Rejection.HEADER] shouldBe Rejection.Overload.token
                        val retryAfter = checkNotNull(refused.headers[HttpHeaders.RetryAfter]).toInt()
                        (retryAfter in 1..MAX_RETRY_SECONDS) shouldBe true
                        client.get(urlOf(port, READY)).status shouldBe HttpStatusCode.OK
                        gates.release.complete(Unit)
                        pending.await().status shouldBe HttpStatusCode.OK
                    }
                }
            }
        }
    }

    context("the drain") {
        test("refuses new calls with 503 and lets a call that already arrived finish") {
            val pki = TestPki.create()
            val tls = publicContext(pki)
            val gates = Gates()
            withTestService(configure = {
                kaddon {
                    server {
                        http {
                            host = LOOPBACK
                            port = Port(0)
                            this.tls = tls
                        }
                    }
                    install(slow(gates))
                }
            }) { tested ->
                val port = checkNotNull(checkNotNull(tested.addon(Server)).httpPort)
                trustingClient(pki).use { client ->
                    coroutineScope {
                        val pending = async { client.get(urlOf(port, SLOW_PATH)) }
                        gates.entered.await()
                        val stopping = async { tested.stop() }
                        val refused = refusedOf { client.get(urlOf(port, READY)) }
                        refused.status shouldBe HttpStatusCode.ServiceUnavailable
                        refused.headers[HttpHeaders.RetryAfter] shouldBe "1"
                        refused.headers[Rejection.HEADER] shouldBe Rejection.Drain.token
                        gates.release.complete(Unit)
                        pending.await().bodyAsText() shouldBe "done"
                        stopping.await()
                    }
                }
            }
        }
    }

    context("a port that is taken") {
        test("fails the start of the second service") {
            withTestService(configure = {
                kaddon {
                    install(Server) {
                        http {
                            host = LOOPBACK
                            port = Port(0)
                            isTlsDisabled = true
                        }
                    }
                }
            }) { first ->
                val taken = checkNotNull(checkNotNull(first.addon(Server)).httpPort)
                shouldThrow<IllegalStateException> {
                    withTestService(name = "second", configure = {
                        kaddon {
                            install(Server) {
                                http {
                                    host = LOOPBACK
                                    port = Port(taken)
                                    isTlsDisabled = true
                                }
                            }
                        }
                    }) { }
                }
            }
        }
    }
})

private suspend fun refusedOf(call: suspend () -> HttpResponse): HttpResponse {
    var response = call()
    var polls = 0
    while (!isRefused(response) && polls < MAX_POLLS) {
        delay(POLL_MILLIS.milliseconds)
        response = call()
        polls += 1
    }
    return response
}

private fun isRefused(response: HttpResponse): Boolean =
    response.status == HttpStatusCode.ServiceUnavailable && response.headers[HttpHeaders.RetryAfter] != null
