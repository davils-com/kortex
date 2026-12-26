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

package com.davils.kortex.network.enrollment

import com.davils.kaddon.core.addon.Addon
import com.davils.konnect.core.port.Port
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.fixture.pki.TestPki
import com.davils.kortex.fixture.pki.meshClient
import com.davils.kortex.fixture.pki.meshServer
import com.davils.kortex.network.client.Clients
import com.davils.kortex.network.client.ServiceClients
import com.davils.kortex.network.client.fixture.SilentHost
import com.davils.kortex.network.client.fixture.withProxyOfTheProcess
import com.davils.kortex.network.enrollment.fixture.HANDED_OVER
import com.davils.kortex.network.enrollment.fixture.IssuingDesk
import com.davils.kortex.network.enrollment.fixture.SEQUENCE
import com.davils.kortex.network.enrollment.fixture.overloaded
import com.davils.kortex.network.enrollment.fixture.standIn
import com.davils.kortex.network.server.Listeners
import com.davils.kortex.network.server.Server
import com.davils.kortex.testing.withTestService
import com.davils.krypt.core.SecretText
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.tls.ClientAuthentication
import com.davils.krypt.tls.TlsRole
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe

private const val AUTHORITY: String = "authority"
private const val ORDERS: String = "orders"
private const val LOOPBACK: String = "127.0.0.1"
private const val LOST: String = "authority.invalid"
private const val STOLEN: String = "0011223344556677.stolen"

private suspend fun withStandIn(
    pki: TestPki,
    address: String = LOOPBACK,
    authority: Addon<*, *, *> = standIn(IssuingDesk(pki = pki, service = ORDERS)),
    block: suspend (Listeners) -> Unit,
) {
    val trusted = pki.meshServer(AUTHORITY)
    val open = pki.context(role = TlsRole.Server, identity = pki.svid(AUTHORITY)) {
        clientAuthentication = ClientAuthentication.None
        applicationProtocols = listOf("h2", "http/1.1")
    }
    withTestService(name = AUTHORITY, configure = {
        kaddon {
            install(Server) {
                mesh {
                    host = LOOPBACK
                    port = Port(0)
                    tls = trusted
                }
                bootstrap {
                    host = address
                    port = Port(0)
                    tls = open
                }
            }
            install(authority)
        }
    }) { tested -> block(checkNotNull(tested.addon(Server))) }
}

private suspend fun withClients(
    pki: TestPki,
    listeners: Listeners,
    service: String = ORDERS,
    block: suspend (ServiceClients) -> Unit,
) {
    val context = pki.meshClient(service = service, peer = AUTHORITY)
    withTestService(name = service, configure = {
        kaddon {
            install(Clients) {
                tls = context
                target(AUTHORITY) { mesh(host = LOOPBACK, port = Port(checkNotNull(listeners.meshPort))) }
            }
        }
    }) { tested -> block(checkNotNull(tested.addon(Clients))) }
}

private suspend fun enrolledWith(
    pki: TestPki,
    listeners: Listeners,
    handed: String = HANDED_OVER,
    trusted: TestPki = pki,
    reached: List<String> = listOf(LOOPBACK),
): Outcome<Enrolled, EnrollmentFailure> = enroll(Crypto()) {
    hosts = reached
    port = Port(checkNotNull(listeners.bootstrapPort))
    trustDomain = TestPki.TRUST_DOMAIN
    anchors = listOf(trusted.certificate)
    token = SecretText.of(handed)
}

class EnrollmentIntegrationTest : FunSpec({
    context("a service without a certificate") {
        test("gets one for its own key with its token and learns the authorities to trust") {
            val pki = TestPki.create()
            withStandIn(pki) { listeners ->
                val enrolled = checkNotNull(enrolledWith(pki, listeners).getOrNull())
                enrolled.subject shouldBe pki.idOf(ORDERS)
                enrolled.anchors shouldBe listOf(pki.certificate)
                enrolled.sequence shouldBe SEQUENCE
                enrolled.toString().contains(HANDED_OVER) shouldBe false
            }
        }

        test("reaches the authority over IPv6, however its address is written") {
            val pki = TestPki.create()
            withStandIn(pki, address = "::1") { listeners ->
                val port = checkNotNull(listeners.bootstrapPort)
                listOf("[::1]:$port", "::1", "[0:0:0:0:0:0:0:1]:$port").forEach { host ->
                    val enrolled = enrolledWith(pki, listeners, reached = listOf(host))
                    checkNotNull(enrolled.getOrNull()).subject shouldBe pki.idOf(ORDERS)
                }
            }
        }

        test("reaches the authority itself, whatever proxy the process has") {
            val pki = TestPki.create()
            withStandIn(pki) { listeners ->
                SilentHost().use { proxy ->
                    val enrolled = withProxyOfTheProcess(proxy.port) { enrolledWith(pki, listeners) }
                    enrolled.getOrNull()?.subject shouldBe pki.idOf(ORDERS)
                }
            }
        }

        test("passes over an instance of the authority it cannot reach") {
            val pki = TestPki.create()
            withStandIn(pki) { listeners ->
                val enrolled = enrolledWith(pki, listeners, reached = listOf(LOST, LOOPBACK))
                checkNotNull(enrolled.getOrNull()).subject shouldBe pki.idOf(ORDERS)
                val own = "$LOOPBACK:${checkNotNull(listeners.bootstrapPort)}"
                val elsewhere = enrolledWith(pki, listeners, reached = listOf("$LOOPBACK:1", own))
                checkNotNull(elsewhere.getOrNull()).subject shouldBe pki.idOf(ORDERS)
                val lost = enrolledWith(pki, listeners, reached = listOf(LOST))
                lost.failureOrNull() shouldBe EnrollmentFailure.Unreachable
            }
        }

        test("learns that an overloaded authority is unavailable, not that its answer is malformed") {
            val pki = TestPki.create()
            withStandIn(pki, authority = overloaded()) { listeners ->
                enrolledWith(pki, listeners).failureOrNull() shouldBe EnrollmentFailure.Unavailable
            }
        }

        test("is refused with another token and sends it to no authority it does not trust") {
            val pki = TestPki.create()
            withStandIn(pki) { listeners ->
                val refused = enrolledWith(pki, listeners, handed = STOLEN)
                refused.failureOrNull() shouldBe EnrollmentFailure.Refused
                val stranger = enrolledWith(pki, listeners, trusted = TestPki.create())
                stranger.failureOrNull() shouldBe EnrollmentFailure.Unreachable
            }
        }
    }

    context("a service of the mesh") {
        test("renews its certificate with a new key and reads the authorities with their version") {
            val pki = TestPki.create()
            withStandIn(pki) { listeners ->
                withClients(pki, listeners) { clients ->
                    val first = checkNotNull(renew(clients, Crypto()).getOrNull())
                    val second = checkNotNull(renew(clients, Crypto()).getOrNull())
                    second.subject shouldBe first.subject
                    second.identity.certificate.publicKey shouldNotBe first.identity.certificate.publicKey
                    val trusted = checkNotNull(trustBundle(clients, Crypto()).getOrNull())
                    trusted.anchors shouldBe listOf(pki.certificate)
                    trusted.sequence shouldBe SEQUENCE
                }
            }
        }

        test("cannot renew the certificate of another service") {
            val pki = TestPki.create()
            withStandIn(pki) { listeners ->
                withClients(pki, listeners, service = "payments") { clients ->
                    renew(clients, Crypto()).failureOrNull() shouldBe EnrollmentFailure.Denied
                }
            }
        }
    }
})
