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

package com.davils.kortex.network.server.internal.tls

import com.davils.kollect.core.MeterRegistry
import com.davils.kollect.core.meterRegistry
import com.davils.kollect.core.snapshot.SumPoint
import com.davils.kortex.fixture.pki.TestPki
import com.davils.kortex.network.server.Exposure
import com.davils.krypt.tls.TlsRole
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.server.application.install
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import io.netty.buffer.ByteBuf
import io.netty.buffer.Unpooled
import io.netty.channel.embedded.EmbeddedChannel
import io.netty.handler.codec.DecoderException
import io.netty.handler.ssl.SslHandler
import io.netty.handler.ssl.SslHandshakeCompletionEvent
import java.nio.ByteBuffer
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.microseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

private const val SERVICE: String = "orders"
private const val PATH: String = "/session"
private const val REFUSED: String = "kortex.server.handshakes.refused"

private val direct: Executor = Executor { task -> task.run() }

private fun signalsOf(meters: MeterRegistry = meterRegistry()): HandshakeSignals =
    HandshakeSignals(exposure = Exposure.Public, events = null, meters = meters, timeSource = TestTimeSource())

private fun refusalsOf(meters: MeterRegistry): Double {
    val families = meters.snapshot().families
    val refused = families.firstOrNull { family -> family.descriptor.name.value == REFUSED }
    return refused?.points.orEmpty().sumOf { point -> (point as SumPoint).value }
}

private fun helloOf(pki: TestPki): ByteBuf {
    val engine = pki.context(role = TlsRole.Client).createEngine()
    val hello = ByteBuffer.allocate(engine.session.packetBufferSize)
    engine.wrap(ByteBuffer.allocate(0), hello)
    hello.flip()
    return Unpooled.wrappedBuffer(hello)
}

class SecureChannelTest : FunSpec({
    context("a secure channel") {
        test("refuses a context of the client role") {
            val pki = TestPki.create()
            val client = pki.context(role = TlsRole.Client)
            shouldThrow<IllegalArgumentException> {
                SecureChannel(
                    context = client,
                    executor = direct,
                    handshakeTimeout = 1.seconds,
                    signals = signalsOf(),
                )
            }
        }

        test("refuses a handshake timeout that is not positive") {
            val pki = TestPki.create()
            val server = pki.context(role = TlsRole.Server, identity = pki.svid(SERVICE))
            shouldThrow<IllegalArgumentException> {
                SecureChannel(
                    context = server,
                    executor = direct,
                    handshakeTimeout = Duration.ZERO,
                    signals = signalsOf(),
                )
            }
        }
    }

    context("the handshakes of a listener") {
        test("take a place with their ClientHello, are refused past their limit and counted until they end") {
            val pki = TestPki.create()
            val server = pki.context(role = TlsRole.Server, identity = pki.svid(SERVICE))
            val meters = meterRegistry()
            val channel = SecureChannel(
                context = server,
                executor = direct,
                handshakeTimeout = 1.seconds,
                signals = signalsOf(meters),
                maxHandshakes = 1,
            )
            val silent = EmbeddedChannel()
            channel.install(silent.pipeline())
            val first = EmbeddedChannel()
            channel.install(first.pipeline())
            channel.inHandshake shouldBe 0
            first.writeInbound(helloOf(pki))
            channel.inHandshake shouldBe 1
            val second = EmbeddedChannel()
            channel.install(second.pipeline())
            second.writeInbound(helloOf(pki))
            second.isOpen shouldBe false
            silent.isOpen shouldBe true
            channel.inHandshake shouldBe 1
            refusalsOf(meters) shouldBe 1.0
            first.close()
            first.runPendingTasks()
            channel.inHandshake shouldBe 0
        }

        test("end without an exception for the engine when they fail, and are counted") {
            val pki = TestPki.create()
            val server = pki.context(role = TlsRole.Server, identity = pki.svid(SERVICE))
            val meters = meterRegistry()
            val channel = SecureChannel(
                context = server,
                executor = direct,
                handshakeTimeout = 1.seconds,
                signals = signalsOf(meters),
            )
            val broken = EmbeddedChannel()
            channel.install(broken.pipeline())
            broken.writeInbound(helloOf(pki))
            broken.writeInbound(Unpooled.copiedBuffer("GET / HTTP/1.1", Charsets.US_ASCII))
            broken.checkException()
            broken.isOpen shouldBe false
            channel.inHandshake shouldBe 0
            refusalsOf(meters) shouldBe 1.0
        }

        test("have a time limit even below a millisecond") {
            val pki = TestPki.create()
            val server = pki.context(role = TlsRole.Server, identity = pki.svid(SERVICE))
            val channel = SecureChannel(
                context = server,
                executor = direct,
                handshakeTimeout = 900.microseconds,
                signals = signalsOf(),
            )
            val slow = EmbeddedChannel()
            slow.freezeTime()
            channel.install(slow.pipeline())
            slow.writeInbound(helloOf(pki))
            val handler = slow.pipeline().get(SslHandler::class.java)
            handler.handshakeTimeoutMillis shouldBe 1L
            slow.close()
        }

        test("leave every failure but those of TLS to the engine once they succeeded") {
            val connection = EmbeddedChannel(HandshakeGuard())
            connection.pipeline().fireUserEventTriggered(SslHandshakeCompletionEvent.SUCCESS)
            val broken = IllegalStateException("The handler failed")
            connection.pipeline().fireExceptionCaught(broken)
            shouldThrow<IllegalStateException> { connection.checkException() } shouldBe broken
            connection.isOpen shouldBe true
            connection.pipeline().fireExceptionCaught(DecoderException(SSLException("bad_record_mac")))
            connection.checkException()
            connection.isOpen shouldBe false
        }

        test("close a connection that stays silent or does not speak TLS and count it") {
            val pki = TestPki.create()
            val server = pki.context(role = TlsRole.Server, identity = pki.svid(SERVICE))
            val meters = meterRegistry()
            val channel = SecureChannel(
                context = server,
                executor = direct,
                handshakeTimeout = 1.seconds,
                signals = signalsOf(meters),
            )
            val silent = EmbeddedChannel()
            channel.install(silent.pipeline())
            silent.advanceTimeBy(1, TimeUnit.SECONDS)
            silent.runScheduledPendingTasks()
            silent.isOpen shouldBe false
            refusalsOf(meters) shouldBe 1.0
            val plain = EmbeddedChannel()
            channel.install(plain.pipeline())
            plain.writeInbound(Unpooled.copiedBuffer("GET / HTTP/1.1", Charsets.US_ASCII))
            plain.isOpen shouldBe false
            channel.inHandshake shouldBe 0
        }
    }

    context("the sessions of calls") {
        test("are absent for a call of an engine other than Netty") {
            testApplication {
                application {
                    install(TlsSessions)
                    routing {
                        get(PATH) {
                            val isPresent = call.attributes.contains(TlsSessionKey) || sessionOf(call) != null
                            call.respondText(isPresent.toString())
                        }
                    }
                }
                client.get(PATH).bodyAsText() shouldBe "false"
            }
        }
    }
})
