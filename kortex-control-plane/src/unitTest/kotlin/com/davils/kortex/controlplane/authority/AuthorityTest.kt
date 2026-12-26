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

import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.principal.principal
import com.davils.kore.core.principal.withPrincipal
import com.davils.kortex.controlplane.authority.fixture.ORDERS
import com.davils.kortex.controlplane.authority.fixture.Root
import com.davils.kortex.controlplane.authority.fixture.SERVICE
import com.davils.kortex.controlplane.authority.fixture.TRUST_DOMAIN
import com.davils.kortex.controlplane.authority.fixture.intermediateOf
import com.davils.kortex.controlplane.authority.fixture.rootOf
import com.davils.kortex.controlplane.authority.fixture.value
import com.davils.kortex.controlplane.authority.internal.api.CertificatesApi
import com.davils.kortex.controlplane.authority.internal.api.EnrollmentApi
import com.davils.kortex.controlplane.authority.internal.api.RevocationsApi
import com.davils.kortex.controlplane.authority.internal.api.TrustApi
import com.davils.kortex.controlplane.authority.internal.issuance.CachedList
import com.davils.kortex.controlplane.etcd.Etcd
import com.davils.kortex.fixture.etcd.memory
import com.davils.kortex.fixture.etcd.withMemoryEtcd
import com.davils.kortex.fixture.server.UnboundServer
import com.davils.kortex.network.api.authority.model.AuthorityEnrollmentRequest
import com.davils.kortex.network.api.authority.model.AuthorityRenewalRequest
import com.davils.kortex.network.api.authority.operation.AuthorityBundleResponse
import com.davils.kortex.network.api.authority.operation.AuthorityEnrollResponse
import com.davils.kortex.network.api.authority.operation.AuthorityRenewResponse
import com.davils.kortex.network.api.authority.operation.AuthorityRevocationsResponse
import com.davils.kortex.testing.withTestService
import com.davils.krypt.asn1.DerInteger
import com.davils.krypt.core.algorithm.KeyType
import com.davils.krypt.spiffe.TrustDomain
import com.davils.krypt.x509.Certificate
import com.davils.krypt.x509.request.CertificationRequest
import com.davils.krypt.x509.request.CertificationRequests
import com.davils.kvant.core.EtcdClient
import io.kotest.assertions.throwables.shouldThrowAny
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlinx.io.bytestring.ByteString
import kotlin.io.encoding.Base64
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

private const val SPEC_TIMEOUT: Long = 60_000L
private const val FEDERATION: String = "federation"

private val foreign: TrustDomain = TrustDomain.of("foreign.test")
private val patience = 20.seconds
private val poll = 100.milliseconds
private val lapsed = 2_500.milliseconds

private suspend fun <R> withAuthority(
    root: Root,
    limit: Int = AuthorityBuilder.DEFAULT_MAX_CERTIFICATES,
    block: suspend (IssuingAuthority, EtcdClient) -> R,
): R = withMemoryEtcd { etcd ->
    withTestService(configure = {
        kaddon {
            install(UnboundServer)
            install(Etcd) { memory(etcd) }
            install(Authority) {
                crypto = root.crypto
                certificate = root.certificate
                signer = root.signer
                trustDomain = TRUST_DOMAIN
                crlInterval = 1.seconds
                leadership = 2.seconds
                maxCertificates = limit
            }
        }
    }) { tested -> block(checkNotNull(tested.addon(Authority)), checkNotNull(tested.addon(Etcd))) }
}

private suspend fun <R> withAnchored(
    cell: Root,
    trusted: List<Certificate>,
    between: List<Certificate> = emptyList(),
    block: suspend (IssuingAuthority) -> R,
): R = withMemoryEtcd { etcd ->
    withTestService(configure = {
        kaddon {
            install(UnboundServer)
            install(Etcd) { memory(etcd) }
            install(Authority) {
                crypto = cell.crypto
                certificate = cell.certificate
                signer = cell.signer
                trustDomain = TRUST_DOMAIN
                anchors = trusted
                intermediates = between
            }
        }
    }) { tested -> block(checkNotNull(tested.addon(Authority))) }
}

private suspend fun <R> withFederated(cell: Root, federation: Root, block: suspend (IssuingAuthority) -> R): R =
    withMemoryEtcd { etcd ->
        withTestService(configure = {
            kaddon {
                install(UnboundServer)
                install(Etcd) { memory(etcd) }
                install(Authority) {
                    crypto = cell.crypto
                    certificate = cell.certificate
                    signer = cell.signer
                    trustDomain = TRUST_DOMAIN
                    federationRoot = federation.certificate
                }
            }
        }) { tested -> block(checkNotNull(tested.addon(Authority))) }
    }

private suspend fun Root.request(): CertificationRequest {
    val pair = crypto.keys.generate(KeyType.P256)
    return CertificationRequests(crypto).create(crypto.signatures.signer(pair.privateKey)) { }
}

private fun textOf(request: CertificationRequest): String = Base64.encode(request.encoded.toByteArray())

private fun JoinToken.revealed(): String = text.reveal { chars -> String(chars) }

class AuthorityTest : FunSpec({
    timeout = SPEC_TIMEOUT

    context("an authority") {
        test("hands out a join token for its trust domain that enrolls once") {
            val root = rootOf()
            withAuthority(root) { authority, _ ->
                val token = authority.token(ORDERS).value()
                token.toString() shouldNotContain token.revealed()
                token.subject shouldBe authority.trustDomain.idOf(SERVICE, ORDERS)
                val request = root.request().encoded
                val chain = authority.enrolled(token = token.revealed(), request = request).value()
                chain.size shouldBe 1
                val checked11 = authority
                    .enrolled(
                        token = token.revealed(),
                        request = request,
                    )
                checked11.failureOrNull() shouldBe AuthorityFailure.InvalidToken
                val checked10 = authority
                    .token(
                        subject = foreign.idOf(ORDERS),
                        ttl = 1.seconds,
                    )
                checked10.failureOrNull() shouldBe AuthorityFailure.Denied
                val checked9 = authority
                    .token(
                        subject = authority.trustDomain.id,
                        ttl = 1.seconds,
                    )
                checked9.failureOrNull() shouldBe AuthorityFailure.Denied
                authority.token(ORDERS, ttl = 0.seconds).failureOrNull() shouldBe AuthorityFailure.InvalidTtl
                authority.token(ORDERS, ttl = 2.days).failureOrNull() shouldBe AuthorityFailure.InvalidTtl
            }
        }

        test("refuses every token it did not hand out, one with another secret and one that expired") {
            val root = rootOf()
            withAuthority(root) { authority, _ ->
                val request = root.request().encoded
                val other = authority.token(ORDERS).value()
                val wrongSecret = other.id + "." + "A".repeat(43)
                val forged = listOf(
                    "",
                    "x",
                    "x.y.z",
                    "zz11223344556677.AAAA",
                    "AABBCCDDEEFF0011." + "A".repeat(43),
                    "0011223344556677.!!!!",
                    wrongSecret,
                )
                forged.forEach { text ->
                    val checked8 = authority
                        .enrolled(
                            token = text,
                            request = request,
                        )
                    checked8.failureOrNull() shouldBe AuthorityFailure.InvalidToken
                }
                val short = authority.token(ORDERS, ttl = 1.seconds).value()
                delay(lapsed)
                val checked7 = authority
                    .enrolled(
                        token = short.revealed(),
                        request = request,
                    )
                checked7.failureOrNull() shouldBe AuthorityFailure.InvalidToken
            }
        }

        test("issues only to the holder of a key it can prove, for an identity of its trust domain") {
            val root = rootOf()
            withAuthority(root) { authority, _ ->
                val token = authority.token(ORDERS).value()
                val checked6 = authority
                    .enrolled(
                        token = token.revealed(),
                        request = ByteString(byteArrayOf(1, 2)),
                    )
                checked6.failureOrNull() shouldBe
                    AuthorityFailure.InvalidRequest
                val genuine = root.request()
                val tampered = genuine.encoded.toByteArray()
                tampered[tampered.size - 1] = (tampered[tampered.size - 1] + 1).toByte()
                val checked5 = authority
                    .renewed(
                        request = ByteString(tampered),
                        subject = token.subject,
                    )
                checked5.failureOrNull() shouldBe AuthorityFailure.InvalidRequest
                val checked4 = authority
                    .enrolled(
                        token = token.revealed(),
                        request = ByteString(tampered),
                    )
                checked4.failureOrNull() shouldBe AuthorityFailure.InvalidRequest
                val checked3 = authority
                    .renewed(
                        request = ByteString(byteArrayOf(1)),
                        subject = token.subject,
                    )
                checked3.failureOrNull() shouldBe AuthorityFailure.InvalidRequest
                val checked2 = authority
                    .issue(
                        request = genuine,
                        subject = foreign.idOf(ORDERS),
                    )
                checked2.failureOrNull() shouldBe AuthorityFailure.Denied
                val issued = authority.issue(request = genuine, subject = token.subject).value()
                authority.anchors shouldBe listOf(root.certificate)
                authority.revoke(issued.first().serialNumber).value()
                authority.revoke(issued.first().serialNumber).failureOrNull() shouldBe AuthorityFailure.NotRevocable
                authority.revoke(DerInteger.of(1L)).failureOrNull() shouldBe AuthorityFailure.NotRevocable
                authority.toString() shouldBe "IssuingAuthority($TRUST_DOMAIN)"
            }
        }

        test("issues a service no more certificates than its limit, and another one still gets its own") {
            val root = rootOf()
            withAuthority(root, limit = 1) { authority, _ ->
                val request = root.request()
                val orders = authority.trustDomain.idOf(SERVICE, ORDERS)
                val payments = authority.trustDomain.idOf(SERVICE, "payments")
                authority.issue(request = request, subject = orders).value().size shouldBe 1
                val renewed = authority.renewed(request = request.encoded, subject = orders)
                renewed.failureOrNull() shouldBe AuthorityFailure.Unavailable
                authority.issue(request = request, subject = payments).value().size shouldBe 1
            }
        }

        test("publishes its revocation lists as the elected leader") {
            val root = rootOf()
            withAuthority(root) { authority, client ->
                val trust = TrustApi { authority }
                val served = RevocationsApi { CachedList(client = client, timeSource = TimeSource.Monotonic) }
                withTimeout(patience) {
                    while (served.revocations() !is AuthorityRevocationsResponse.Ok) delay(poll)
                }
                trust
                    .bundle()
                    .shouldBeInstanceOf<AuthorityBundleResponse.Ok>()
            }
        }
    }

    context("the API of an authority") {
        test("enrolls for a token and renews for the SPIFFE id of the caller, and refuses everything else") {
            val root = rootOf()
            withAuthority(root) { authority, _ ->
                val enrollment = EnrollmentApi { authority }
                val certificates = CertificatesApi { authority }
                val request = textOf(root.request())
                val token = authority.token(ORDERS).value()
                enrollment
                    .enroll(AuthorityEnrollmentRequest(token = token.revealed(), request = request))
                    .shouldBeInstanceOf<AuthorityEnrollResponse.Ok>()
                enrollment
                    .enroll(AuthorityEnrollmentRequest(token = token.revealed(), request = request))
                    .shouldBeInstanceOf<AuthorityEnrollResponse.Unauthorized>()
                enrollment
                    .enroll(AuthorityEnrollmentRequest(token = token.revealed(), request = "!!!!"))
                    .shouldBeInstanceOf<AuthorityEnrollResponse.BadRequest>()
                enrollment
                    .enroll(AuthorityEnrollmentRequest(token = token.revealed(), request = "AQID"))
                    .shouldBeInstanceOf<AuthorityEnrollResponse.BadRequest>()
                val renewal = AuthorityRenewalRequest(request = request)
                certificates.renew(renewal).shouldBeInstanceOf<AuthorityRenewResponse.Forbidden>()
                val checked1 = certificates
                    .renew(
                        AuthorityRenewalRequest(request = "!!!!"),
                    )
                checked1.shouldBeInstanceOf<AuthorityRenewResponse.Forbidden>()
                withPrincipal(
                    principal("ipc:orders"),
                ) { certificates.renew(renewal) }.shouldBeInstanceOf<AuthorityRenewResponse.Forbidden>()
                withPrincipal(principal(foreign.idOf(ORDERS).text)) { certificates.renew(renewal) }
                    .shouldBeInstanceOf<AuthorityRenewResponse.Forbidden>()
                withPrincipal(
                    principal(token.subject.text),
                ) { certificates.renew(AuthorityRenewalRequest(request = "AQID")) }
                    .shouldBeInstanceOf<AuthorityRenewResponse.BadRequest>()
                withPrincipal(principal(token.subject.text)) { certificates.renew(renewal) }
                    .shouldBeInstanceOf<AuthorityRenewResponse.Ok>()
            }
        }

        test("starts only with a certificate that leads to one of its anchors") {
            val federation = rootOf(name = FEDERATION)
            val cell = federation.intermediateOf(pathLength = 1)
            val site = cell.intermediateOf(validity = 1.days)
            withAnchored(cell, listOf(federation.certificate)) { authority ->
                authority.anchors shouldBe listOf(federation.certificate)
            }
            val former = rootOf(name = "former")
            shouldThrowAny { withAnchored(cell, listOf(former.certificate)) { } }
            shouldThrowAny { withAnchored(site, listOf(federation.certificate)) { } }
            withAnchored(
                cell = site,
                trusted = listOf(federation.certificate),
                between = listOf(cell.certificate),
            ) { authority ->
                authority.configuration.intermediates shouldBe listOf(cell.certificate)
            }
        }

        test("starts in a federation only with an intermediate that validates against the root") {
            val federation = rootOf(name = FEDERATION)
            val cell = federation.intermediateOf()
            withFederated(cell, federation) { authority -> authority.trustDomain shouldBe TrustDomain.of(TRUST_DOMAIN) }
            val impostor = rootOf(name = FEDERATION)
            shouldThrowAny { withFederated(cell, impostor) { } }
        }
    }
})
