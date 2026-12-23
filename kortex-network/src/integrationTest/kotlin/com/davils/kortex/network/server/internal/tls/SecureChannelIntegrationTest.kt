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
import com.davils.kortex.network.server.internal.tls.fixture.INFO_PATH
import com.davils.kortex.network.server.internal.tls.fixture.PEER_PATH
import com.davils.kortex.network.server.internal.tls.fixture.SERVICE_INSTANCE
import com.davils.kortex.network.server.internal.tls.fixture.SERVICE_NAME
import com.davils.kortex.network.server.internal.tls.fixture.SERVICE_VERSION
import com.davils.kortex.network.server.internal.tls.fixture.call
import com.davils.kortex.network.server.internal.tls.fixture.clientContext
import com.davils.kortex.network.server.internal.tls.fixture.expecting
import com.davils.kortex.network.server.internal.tls.fixture.serverContext
import com.davils.kortex.network.server.internal.tls.fixture.withListener
import com.davils.krypt.spiffe.SpiffeId
import com.davils.krypt.tls.peer.SpiffeAuthorizer
import io.kotest.assertions.throwables.shouldThrowAny
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpProtocolVersion
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.http.HttpClient as JdkHttpClient

private const val PAYMENTS: String = "payments"
private const val INVENTORY: String = "inventory"

class SecureChannelIntegrationTest : FunSpec({
    context("a peer of the trust domain") {
        test("is served over h2 negotiated by ALPN and is known by its SPIFFE id") {
            val pki = TestPki.create()
            withListener(serverContext(pki, pki.svid(SERVICE_NAME))) { listener ->
                val caller = clientContext(pki, pki.svid(PAYMENTS), expecting(pki, SERVICE_NAME))
                val response = call(caller, listener.secure(PEER_PATH))
                response.version shouldBe HttpProtocolVersion.HTTP_2_0
                response.bodyAsText() shouldBe pki.idOf(PAYMENTS).text
            }
        }

        test("is served over http/1.1 when it offers nothing else") {
            val pki = TestPki.create()
            withListener(serverContext(pki, pki.svid(SERVICE_NAME))) { listener ->
                val caller = clientContext(pki, pki.svid(PAYMENTS), expecting(pki, SERVICE_NAME))
                val response = call(caller, listener.secure(PEER_PATH), JdkHttpClient.Version.HTTP_1_1)
                response.version shouldBe HttpProtocolVersion.HTTP_1_1
                response.bodyAsText() shouldBe pki.idOf(PAYMENTS).text
            }
        }
    }

    context("the handshake") {
        test("refuses a client without a certificate") {
            val pki = TestPki.create()
            withListener(serverContext(pki, pki.svid(SERVICE_NAME))) { listener ->
                val anonymous = clientContext(pki, identity = null, authorizer = expecting(pki, SERVICE_NAME))
                shouldThrowAny { call(anonymous, listener.secure(PEER_PATH)) }
            }
        }

        test("refuses a client whose certificate another authority issued") {
            val pki = TestPki.create()
            val foreign = TestPki.create(trustDomain = "other.test")
            withListener(serverContext(pki, pki.svid(SERVICE_NAME))) { listener ->
                val stranger = clientContext(pki, foreign.svid(PAYMENTS), expecting(pki, SERVICE_NAME))
                shouldThrowAny { call(stranger, listener.secure(PEER_PATH)) }
            }
        }

        test("lets the client refuse a server with an unexpected SPIFFE id") {
            val pki = TestPki.create()
            withListener(serverContext(pki, pki.svid(SERVICE_NAME))) { listener ->
                val caller = clientContext(pki, pki.svid(PAYMENTS), expecting(pki, INVENTORY))
                shouldThrowAny { call(caller, listener.secure(PEER_PATH)) }
            }
        }

        test("refuses plain text") {
            val pki = TestPki.create()
            withListener(serverContext(pki, pki.svid(SERVICE_NAME))) { listener ->
                shouldThrowAny { call(context = null, url = listener.plain(PEER_PATH)) }
            }
        }
    }

    context("a listener without TLS") {
        test("hands no session to the call") {
            withListener(context = null) { listener ->
                val response = call(context = null, url = listener.plain(PEER_PATH), JdkHttpClient.Version.HTTP_1_1)
                response.bodyAsText() shouldBe ""
            }
        }
    }

    context("the generated system API") {
        test("answers who the service is over the secure channel") {
            val pki = TestPki.create()
            withListener(serverContext(pki, pki.svid(SERVICE_NAME))) { listener ->
                val caller = clientContext(pki, pki.svid(PAYMENTS), expecting(pki, SERVICE_NAME))
                val response = call(caller, listener.secure(INFO_PATH))
                response.version shouldBe HttpProtocolVersion.HTTP_2_0
                val info = Json.parseToJsonElement(response.bodyAsText()).jsonObject
                info.mapValues { (_, value) -> value.jsonPrimitive.content } shouldBe mapOf(
                    "name" to SERVICE_NAME,
                    "version" to SERVICE_VERSION,
                    "instance" to SERVICE_INSTANCE,
                )
            }
        }
    }

    context("rotation") {
        test("presents the rotated identity to new connections without a restart") {
            val pki = TestPki.create()
            val seen = MutableStateFlow(emptyList<SpiffeId>())
            val recording = SpiffeAuthorizer.matching(pki.bundles) { id ->
                seen.update { ids -> ids + id }
                true
            }
            val context = serverContext(pki, pki.svid(SERVICE_NAME))
            withListener(context) { listener ->
                val caller = clientContext(pki, pki.svid(PAYMENTS), recording)
                call(caller, listener.secure(PEER_PATH))
                context.rotate(identities = listOf(pki.svid(INVENTORY)))
                call(caller, listener.secure(PEER_PATH))
                seen.value shouldBe listOf(pki.idOf(SERVICE_NAME), pki.idOf(INVENTORY))
            }
        }
    }
})
