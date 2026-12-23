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

import com.davils.kortex.fixture.pki.TestPki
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
import io.netty.channel.embedded.EmbeddedChannel
import java.util.concurrent.Executor
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val PATH: String = "/session"

private val direct: Executor = Executor { task -> task.run() }

class SecureChannelTest : FunSpec({
    context("a secure channel") {
        test("refuses a context of the client role") {
            val pki = TestPki.create()
            val client = pki.context(role = TlsRole.Client)
            shouldThrow<IllegalArgumentException> {
                SecureChannel(context = client, executor = direct, handshakeTimeout = 1.seconds)
            }
        }

        test("refuses a handshake timeout that is not positive") {
            val pki = TestPki.create()
            val server = pki.context(role = TlsRole.Server, identity = pki.svid("orders"))
            shouldThrow<IllegalArgumentException> {
                SecureChannel(context = server, executor = direct, handshakeTimeout = Duration.ZERO)
            }
        }
    }

    context("the handshakes of a listener") {
        test("are refused past their limit by closing the connection, and counted until they end") {
            val pki = TestPki.create()
            val server = pki.context(role = TlsRole.Server, identity = pki.svid("orders"))
            val channel = SecureChannel(
                context = server,
                executor = direct,
                handshakeTimeout = 1.seconds,
                maxHandshakes = 1,
            )
            val first = EmbeddedChannel()
            channel.install(first.pipeline())
            channel.inHandshake shouldBe 1
            val second = EmbeddedChannel()
            channel.install(second.pipeline())
            second.isOpen shouldBe false
            channel.inHandshake shouldBe 1
            first.close()
            first.runPendingTasks()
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
