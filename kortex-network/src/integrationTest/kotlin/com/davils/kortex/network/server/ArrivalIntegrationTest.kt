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
import com.davils.konnect.ipc.core.address.IpcAddress
import com.davils.kortex.fixture.pki.TestPki
import com.davils.kortex.network.server.fixture.ArrivalLimits
import com.davils.kortex.network.server.fixture.Gates
import com.davils.kortex.network.server.fixture.H2
import com.davils.kortex.network.server.fixture.HTTP_1_1
import com.davils.kortex.network.server.fixture.LOOPBACK
import com.davils.kortex.network.server.fixture.UPLOAD_PATH
import com.davils.kortex.network.server.fixture.Unfinished
import com.davils.kortex.network.server.fixture.ipcAddress
import com.davils.kortex.network.server.fixture.ipcClientOf
import com.davils.kortex.network.server.fixture.publicContext
import com.davils.kortex.network.server.fixture.trustingClient
import com.davils.kortex.network.server.fixture.uploading
import com.davils.kortex.testing.withTestService
import com.davils.krypt.tls.TlsContext
import com.davils.krypt.tls.TlsRole
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContainIgnoringCase
import io.kotest.matchers.string.shouldStartWith
import io.ktor.client.HttpClient
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.utils.io.ByteChannel
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.writeStringUtf8
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import java.net.Socket
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val PART: String = "part"
private const val WHOLE: String = "whole"
private const val IPC_URL: String = "http://kortex$UPLOAD_PATH"
private const val NOT_FOUND: String = "HTTP/1.1 404 Not Found"
private const val END: Int = -1

private val testTimeout: Duration = 20.seconds
private val recovery: Duration = 5.seconds
private val poll: Duration = 20.milliseconds
private val tiny: Duration = 200.milliseconds
private val unfinished: Map<String, ByteArray> = mapOf(H2 to Unfinished.http2, HTTP_1_1 to Unfinished.http1)

private fun lines(vararg lines: String): ByteArray = lines.joinToString("\r\n").encodeToByteArray()

private fun AdmissionBuilder.single() {
    algorithm = AdmissionAlgorithm.Fixed
    initialLimit = 1
    minLimit = 1
    maxLimit = 1
}

private suspend fun <R> withUploads(
    limits: ArrivalLimits,
    gates: Gates = Gates(),
    tls: TlsContext? = null,
    address: IpcAddress? = null,
    block: suspend (Int) -> R,
): R = withTestService(configure = {
    kaddon {
        install(Server) {
            headersTimeout = limits.headers
            bodyTimeout = limits.body
            http {
                host = LOOPBACK
                port = Port(0)
                this.tls = tls
                isTlsDisabled = tls == null
                admission { single() }
            }
            if (address != null) {
                ipc {
                    this.address = address
                    admission { single() }
                }
            }
        }
        install(uploading(gates))
    }
}) { tested -> block(checkNotNull(checkNotNull(tested.addon(Server)).httpPort)) }

private fun urlOf(port: Int): String = "https://$LOOPBACK:$port$UPLOAD_PATH"

private suspend fun awaitServed(client: HttpClient, url: String) {
    withTimeout(recovery) {
        while (client.post(url) { setBody(WHOLE) }.status != HttpStatusCode.OK) delay(poll)
    }
}

private suspend fun stalled(client: HttpClient, url: String): HttpResponse {
    val body = ByteChannel()
    body.writeStringUtf8(PART)
    body.flush()
    val content = object : OutgoingContent.ReadChannelContent() {
        override fun readFrom(): ByteReadChannel = body
    }
    return client.post(url) { setBody(content) }
}

private fun secured(pki: TestPki, port: Int, protocol: String): Socket {
    val context = pki.context(role = TlsRole.Client) { applicationProtocols = listOf(protocol) }
    return patient(context.socketFactory().createSocket(LOOPBACK, port))
}

private fun patient(socket: Socket): Socket {
    socket.soTimeout = recovery.inWholeMilliseconds.toInt()
    return socket
}

class ArrivalIntegrationTest : FunSpec({
    context("a call whose connection ends before its body is complete") {
        unfinished.forEach { (protocol, bytes) ->
            test("gives its place back over $protocol").config(timeout = testTimeout) {
                val pki = TestPki.create()
                val gates = Gates()
                withUploads(limits = ArrivalLimits(), gates = gates, tls = publicContext(pki)) { port ->
                    secured(pki = pki, port = port, protocol = protocol).use { socket ->
                        socket.getOutputStream().write(bytes)
                        gates.entered.await()
                    }
                    trustingClient(pki).use { client -> awaitServed(client, urlOf(port)) }
                }
            }
        }
    }

    context("a call whose body stops arriving while its connection stays open") {
        unfinished.forEach { (protocol, bytes) ->
            test("gives its place back over $protocol").config(timeout = testTimeout) {
                val pki = TestPki.create()
                val gates = Gates()
                withUploads(limits = ArrivalLimits(body = tiny), gates = gates, tls = publicContext(pki)) { port ->
                    secured(pki = pki, port = port, protocol = protocol).use { socket ->
                        socket.getOutputStream().write(bytes)
                        gates.entered.await()
                        trustingClient(pki).use { client -> awaitServed(client, urlOf(port)) }
                    }
                }
            }
        }

        test("is answered with 408 on a connection that closes over http/1.1").config(timeout = testTimeout) {
            withUploads(limits = ArrivalLimits(body = tiny)) { port ->
                patient(Socket(LOOPBACK, port)).use { socket ->
                    socket.getOutputStream().write(Unfinished.http1)
                    val received = socket.getInputStream().readAllBytes()
                    val answer = received.decodeToString()
                    answer shouldStartWith "HTTP/1.1 408 "
                    answer shouldContainIgnoringCase "connection: close"
                }
            }
        }

        test("gives its place back over IPC").config(timeout = testTimeout) {
            val address = ipcAddress()
            val gates = Gates()
            withUploads(limits = ArrivalLimits(body = tiny), gates = gates, address = address) { _ ->
                ipcClientOf(address).use { client ->
                    val pending = async { stalled(client, IPC_URL) }
                    gates.entered.await()
                    awaitServed(client, IPC_URL)
                    pending.cancel()
                }
            }
        }
    }

    context("a connection that never sends the headers of a call") {
        test("is closed without TLS").config(timeout = testTimeout) {
            withUploads(limits = ArrivalLimits(headers = tiny)) { port ->
                patient(Socket(LOOPBACK, port)).use { socket ->
                    socket.getOutputStream().write(lines("GET $UPLOAD_PATH HTTP/1.1", "Host:"))
                    socket.getInputStream().read() shouldBe END
                }
            }
        }

        test("is closed after its TLS handshake").config(timeout = testTimeout) {
            val pki = TestPki.create()
            withUploads(limits = ArrivalLimits(headers = tiny), tls = publicContext(pki)) { port ->
                secured(pki = pki, port = port, protocol = H2).use { socket ->
                    socket.getInputStream().read() shouldBe END
                }
            }
        }

        test("outlives the timeout once a call arrived").config(timeout = testTimeout) {
            val request = lines("GET /absent HTTP/1.1", "Host: $LOOPBACK", "", "")
            withUploads(limits = ArrivalLimits(headers = tiny)) { port ->
                patient(Socket(LOOPBACK, port)).use { socket ->
                    val reader = socket.getInputStream().bufferedReader()
                    socket.getOutputStream().write(request)
                    reader.readLine() shouldBe NOT_FOUND
                    delay(tiny + tiny)
                    socket.getOutputStream().write(request)
                    val rest = generateSequence { reader.readLine() }
                    rest.first { line -> line.startsWith("HTTP/1.1") } shouldBe NOT_FOUND
                }
            }
        }
    }
})
