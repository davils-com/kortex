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

package com.davils.kortex.controlplane.authority

import com.davils.konnect.core.port.Port
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kortex.controlplane.authority.fixture.AUTHORITY
import com.davils.kortex.controlplane.authority.fixture.LOOPBACK
import com.davils.kortex.controlplane.authority.fixture.TRUST_DOMAIN
import com.davils.kortex.controlplane.authority.fixture.TestAuthority
import com.davils.kortex.controlplane.authority.fixture.value
import com.davils.kortex.controlplane.etcd.Etcd
import com.davils.kortex.fixture.etcd.memory
import com.davils.kortex.fixture.etcd.withMemoryEtcd
import com.davils.kortex.network.api.authority.client.AuthorityRevocationsClient
import com.davils.kortex.network.api.authority.client.AuthorityTrustClient
import com.davils.kortex.network.api.authority.operation.AuthorityBundleResult
import com.davils.kortex.network.api.authority.operation.AuthorityRevocationsResult
import com.davils.kortex.network.client.Clients
import com.davils.kortex.network.client.ServiceClients
import com.davils.kortex.network.enrollment.EnrollmentFailure
import com.davils.kortex.network.enrollment.enroll
import com.davils.kortex.network.enrollment.renew
import com.davils.kortex.network.server.Listeners
import com.davils.kortex.network.server.Server
import com.davils.kortex.testing.withTestService
import com.davils.krypt.core.SecretText
import com.davils.krypt.keystore.Identity
import com.davils.krypt.tls.TlsContext
import com.davils.krypt.x509.crl.RevocationLists
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.delay
import kotlinx.coroutines.future.await
import kotlinx.coroutines.withTimeout
import java.io.IOException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse.BodyHandlers
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.toJavaDuration

private const val SPEC_TIMEOUT: Long = 120_000L
private const val ORDERS: String = "orders"
private const val BUNDLE_PATH: String = "/authority/bundle"
private const val OK: Int = 200
private const val UNAUTHORIZED: Int = 401

private val patience = 20.seconds
private val short = 4.seconds
private val poll = 200.milliseconds

private suspend fun <R> withAuthority(
    ca: TestAuthority,
    validity: Duration = AuthorityBuilder.DEFAULT_VALIDITY,
    block: suspend (IssuingAuthority, Listeners) -> R,
): R = withMemoryEtcd { etcd ->
    withTestService(name = AUTHORITY, configure = {
        kaddon {
            install(Server) {
                mesh {
                    host = LOOPBACK
                    port = Port(0)
                    tls = ca.own.mesh
                }
                bootstrap {
                    host = LOOPBACK
                    port = Port(0)
                    tls = ca.own.bootstrap
                }
            }
            install(Etcd) { memory(etcd) }
            install(Authority) {
                crypto = ca.crypto
                certificate = ca.root
                signer = ca.signer
                trustDomain = TRUST_DOMAIN
                this.validity = validity
                crlInterval = 1.seconds
                crlValidity = 1.days
                own = ca.own
            }
        }
    }) { tested -> block(checkNotNull(tested.addon(Authority)), checkNotNull(tested.addon(Server))) }
}

private suspend fun TestAuthority.enrolled(listeners: Listeners, token: SecretText, anchors: TestAuthority = this) =
    enroll(crypto) {
        hosts = listOf(LOOPBACK)
        port = Port(checkNotNull(listeners.bootstrapPort))
        trustDomain = TRUST_DOMAIN
        this.anchors = listOf(anchors.root)
        this.token = token
    }

private suspend fun <R> TestAuthority.withOrders(
    identity: Identity,
    port: Int,
    block: suspend (ServiceClients) -> R,
): R = withTestService(name = ORDERS, configure = {
    kaddon {
        install(Clients) {
            tls = meshClient(identity)
            target(AUTHORITY) { mesh(host = LOOPBACK, port = Port(port)) }
        }
    }
}) { tested -> block(checkNotNull(tested.addon(Clients))) }

private suspend fun ServiceClients.isRevoked(ca: TestAuthority, identity: Identity): Boolean {
    val revocations = AuthorityRevocationsClient(api(AUTHORITY) { isDefaultResilience = false })
    val published = revocations.revocations() as? AuthorityRevocationsResult.Ok ?: return false
    val lists = RevocationLists(ca.crypto)
    val list = lists.decode(published.content).value()
    return list.entries.any { entry -> entry.serialNumber == identity.certificate.serialNumber }
}

private fun connected(tls: TlsContext): HttpClient {
    val builder = HttpClient.newBuilder()
    builder.version(HttpClient.Version.HTTP_2)
    builder.sslContext(tls.sslContext).sslParameters(tls.parameters())
    return builder.build()
}

private suspend fun statusOf(client: HttpClient, listeners: Listeners): Int {
    val port = checkNotNull(listeners.meshPort)
    val builder = HttpRequest.newBuilder(URI.create("https://$LOOPBACK:$port$BUNDLE_PATH"))
    val request = builder.timeout(patience.toJavaDuration()).build()
    val answer = client.sendAsync(request, BodyHandlers.discarding()).await()
    return answer.statusCode()
}

class AuthorityIntegrationTest : FunSpec({
    timeout = SPEC_TIMEOUT

    context("a service of the mesh") {
        test("enrolls with a token, renews over mutual TLS, learns the bundle and, on the mesh only, revocations") {
            val ca = TestAuthority.create()
            withAuthority(ca) { authority, listeners ->
                val token = authority.token(ORDERS).value()
                val enrolled = ca.enrolled(listeners, token.text).value()
                enrolled.subject shouldBe ca.idOf(ORDERS)
                ca.enrolled(listeners, token.text).failureOrNull() shouldBe EnrollmentFailure.Refused
                ca.withOrders(enrolled.identity, checkNotNull(listeners.meshPort)) { clients ->
                    val renewed = renew(clients, ca.crypto).value()
                    renewed.subject shouldBe enrolled.subject
                    renewed.identity.certificate.serialNumber shouldNotBe enrolled.identity.certificate.serialNumber
                    val trust = AuthorityTrustClient(clients.api(AUTHORITY))
                    val bundle = trust.bundle().shouldBeInstanceOf<AuthorityBundleResult.Ok>()
                    bundle.body.authorities.size shouldBe 1
                    authority.revoke(enrolled.identity.certificate.serialNumber).value()
                    withTimeout(patience) {
                        while (!clients.isRevoked(ca, enrolled.identity)) delay(poll)
                    }
                }
                ca.withOrders(enrolled.identity, checkNotNull(listeners.bootstrapPort)) { clients ->
                    val trust = AuthorityTrustClient(clients.api(AUTHORITY))
                    trust.bundle().shouldBeInstanceOf<AuthorityBundleResult.Ok>()
                    clients.isRevoked(ca, enrolled.identity) shouldBe false
                }
            }
        }

        test("is refused once its certificate expired, on an open connection, a resumed session and a new one") {
            val ca = TestAuthority.create()
            withAuthority(ca, validity = short) { authority, listeners ->
                val token = authority.token(ORDERS).value()
                val identity = ca.enrolled(listeners, token.text).value().identity
                val tls = ca.meshClient(identity)
                val open = connected(tls)
                statusOf(open, listeners) shouldBe OK
                delay(identity.certificate.notAfter - Clock.System.now())
                val resumed = connected(tls)
                statusOf(resumed, listeners) shouldBe UNAUTHORIZED
                statusOf(open, listeners) shouldBe UNAUTHORIZED
                val strange = connected(ca.meshClient(identity))
                shouldThrow<IOException> { statusOf(strange, listeners) }
            }
        }

        test("cannot enroll with an authority it does not trust, nor with a token of another trust domain") {
            val ca = TestAuthority.create()
            val stranger = TestAuthority.create(name = "stranger")
            withAuthority(ca) { authority, listeners ->
                val token = authority.token(ORDERS).value()
                val checked1 = ca
                    .enrolled(
                        listeners,
                        token.text,
                        anchors = stranger,
                    )
                checked1.failureOrNull() shouldBe EnrollmentFailure.Unreachable
                val forged = SecretText.of("0011223344556677.AAAA")
                ca.enrolled(listeners, forged).failureOrNull() shouldBe EnrollmentFailure.Refused
            }
        }
    }
})
