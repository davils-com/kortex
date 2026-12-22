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

package com.davils.kortex.authority

import com.davils.kapi.runtime.core.response.Headers
import com.davils.konnect.core.port.Port
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kortex.authority.api.model.AuthorityIssued
import com.davils.kortex.authority.api.operation.AuthorityRenewResult
import com.davils.kortex.authority.api.operation.AuthorityRevocationsResponse
import com.davils.kortex.authority.fixture.ORDERS
import com.davils.kortex.authority.fixture.Root
import com.davils.kortex.authority.fixture.SERVICE
import com.davils.kortex.authority.fixture.TRUST_DOMAIN
import com.davils.kortex.authority.fixture.rootOf
import com.davils.kortex.authority.fixture.value
import com.davils.kortex.authority.internal.api.TrustApi
import com.davils.kortex.authority.internal.enrollment.Requests
import com.davils.kortex.authority.internal.issuance.Issuer
import com.davils.kortex.authority.internal.issuance.Publisher
import com.davils.kortex.authority.internal.state.EtcdRepository
import com.davils.kortex.authority.internal.state.Paths
import com.davils.kortex.authority.internal.state.Tokens
import com.davils.kortex.authority.internal.state.Unrecorded
import com.davils.kortex.authority.internal.state.WireToken
import com.davils.kortex.authority.internal.state.encoded
import com.davils.kortex.fixture.etcd.CONFLICT
import com.davils.kortex.fixture.etcd.withClient
import com.davils.kortex.fixture.etcd.withMemoryEtcd
import com.davils.krypt.authority.CertificateAuthority
import com.davils.krypt.authority.IssuanceRequest
import com.davils.krypt.authority.profile.CertificateProfile
import com.davils.krypt.core.SecretText
import com.davils.krypt.core.algorithm.KeyType
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.primitive.signature.Signer
import com.davils.krypt.spiffe.TrustDomain
import com.davils.krypt.x509.Certificate
import com.davils.krypt.x509.name.GeneralName
import com.davils.krypt.x509.name.distinguishedName
import com.davils.krypt.x509.request.CertificationRequests
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.encodeToByteString
import kotlin.io.encoding.Base64
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

private const val SPEC_TIMEOUT: Long = 60_000L

private val phase = 1_500.milliseconds
private val patience = 20.seconds
private val poll = 100.milliseconds
private val encoding: Base64 = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)

private fun textOf(certificate: Certificate): String = Base64.encode(certificate.encoded.toByteArray())

private fun configurationOf(
    root: Root,
    crypto: Crypto? = root.crypto,
    certificate: Certificate? = root.certificate,
    signer: Signer? = root.signer,
    trustDomain: TrustDomain? = TrustDomain.of(TRUST_DOMAIN),
): AuthorityConfiguration = AuthorityConfiguration(
    crypto = crypto,
    certificate = certificate,
    signer = signer,
    trustDomain = trustDomain,
    anchors = emptyList(),
    intermediates = emptyList(),
    validity = 1.minutes,
    tokenTtl = 1.minutes,
    crlInterval = 1.seconds,
    crlValidity = 1.days,
    leadership = 2.seconds,
    bundleSequence = 0L,
    recorded = emptyList(),
)

class CornersTest : FunSpec({
    timeout = SPEC_TIMEOUT

    context("a description that was never validated") {
        test("hands out none of the parts it lacks") {
            val root = rootOf()
            val domain = TrustDomain.of(TRUST_DOMAIN)
            configurationOf(root).material().trustDomain shouldBe domain
            listOf(
                configurationOf(root, crypto = null),
                configurationOf(root, certificate = null),
                configurationOf(root, signer = null),
                configurationOf(root, trustDomain = null),
            ).forEach { configuration -> shouldThrow<IllegalStateException> { configuration.material() } }
            configurationOf(root, trustDomain = null).toString() shouldBe "AuthorityConfiguration(, validity=1m)"
            val enrollment = EnrollmentConfiguration(
                host = "h",
                port = Port(1),
                service = "s",
                trustDomain = null,
                anchors = emptyList(),
                token = null,
                keyType = KeyType.P256,
            )
            shouldThrow<IllegalStateException> { enrollment.tokenOrThrow() }
            shouldThrow<IllegalStateException> { enrollment.trustDomainOrThrow() }
            enrollment.toString() shouldBe "EnrollmentConfiguration(h:1, s, )"
        }
    }

    context("the join tokens") {
        test("refuse a broken record, one taken meanwhile and one without a SPIFFE id, and hold one without a lease") {
            val root = rootOf()
            withMemoryEtcd { etcd ->
                etcd.withClient { broken ->
                    val tokens = Tokens(client = broken, crypto = root.crypto, entropy = { System.nanoTime() })
                    val subject = TrustDomain.of(TRUST_DOMAIN).idOf(SERVICE, ORDERS)
                    broken.failing = setOf("txn")
                    val refused1 = tokens.create(subject = subject, ttl = 1.minutes)
                    refused1.failureOrNull() shouldBe AuthorityFailure.Unavailable
                    broken.failing = setOf("grant")
                    val refused2 = tokens.create(subject = subject, ttl = 1.minutes)
                    refused2.failureOrNull() shouldBe AuthorityFailure.Unavailable
                    broken.failing = setOf(CONFLICT)
                    val refused3 = tokens.create(subject = subject, ttl = 1.minutes)
                    refused3.failureOrNull() shouldBe AuthorityFailure.Unavailable
                    broken.failing = emptySet()

                    suspend fun issued(): Pair<String, String> {
                        val token = tokens.create(subject = subject, ttl = 1.minutes).value()
                        return token.id to token.text.reveal { chars -> String(chars) }
                    }

                    suspend fun digestOf(text: String): ByteArray = root.crypto.digests
                        .digest(ByteString(encoding.decode(text.substringAfter('.'))))
                        .toByteArray()
                    val (corrupt, corruptText) = issued()
                    broken.kv.put(key = Paths.token(corrupt), value = "garbage".encodeToByteString())
                    tokens.consume(corruptText).failureOrNull() shouldBe AuthorityFailure.InvalidToken
                    val (unnamed, unnamedText) = issued()
                    broken.kv.put(
                        key = Paths.token(unnamed),
                        value = encoded(WireToken(digest = digestOf(unnamedText), id = "no id")),
                    )
                    tokens.consume(unnamedText).failureOrNull() shouldBe AuthorityFailure.InvalidToken
                    val (leaseless, leaselessText) = issued()
                    broken.kv.put(
                        key = Paths.token(leaseless),
                        value = encoded(WireToken(digest = digestOf(leaselessText), id = subject.text)),
                    )
                    tokens.consume(leaselessText).value() shouldBe subject
                    val (_, takenText) = issued()
                    val idLength = takenText.indexOf('.')
                    val foreignText = "z".repeat(idLength) + takenText.substring(idLength)
                    tokens.consume(foreignText).failureOrNull() shouldBe AuthorityFailure.InvalidToken
                    broken.failing = setOf(CONFLICT)
                    tokens.consume(takenText).failureOrNull() shouldBe AuthorityFailure.InvalidToken
                    broken.failing = setOf("txn")
                    tokens.consume(takenText).failureOrNull() shouldBe AuthorityFailure.Unavailable
                    broken.failing = setOf("range")
                    tokens.consume(takenText).failureOrNull() shouldBe AuthorityFailure.Unavailable
                    broken.failing = emptySet()
                    tokens.consume(takenText).value() shouldBe subject
                    tokens.consume(takenText).failureOrNull() shouldBe AuthorityFailure.InvalidToken
                }
            }
        }
    }

    context("the parts of an authority") {
        test("refuse what the profile does not allow, etcd in conflict and a list they cannot serve") {
            val root = rootOf()
            withMemoryEtcd { etcd ->
                etcd.withClient { broken ->
                    val repository = EtcdRepository(client = broken, crypto = root.crypto)
                    val ca = CertificateAuthority(
                        crypto = root.crypto,
                        certificate = root.certificate,
                        signer = root.signer,
                        repository = repository,
                    )
                    val issuer = Issuer(crypto = root.crypto, authority = ca, chain = emptyList(), validity = 2.days)
                    val pair = root.crypto.keys.generate(KeyType.P256)
                    val request = CertificationRequests(
                        root.crypto,
                    ).create(root.crypto.signatures.signer(pair.privateKey)) { }
                    val subject = TrustDomain.of(TRUST_DOMAIN).idOf(SERVICE, ORDERS)
                    val checked5 = issuer
                        .issue(
                            request = request,
                            subject = subject,
                        )
                    checked5.failureOrNull() shouldBe AuthorityFailure.InvalidRequest
                    broken.failing = setOf(CONFLICT)
                    shouldThrow<IllegalStateException> { repository.nextCrlNumber() }
                    broken.failing = emptySet()
                    val trust = TrustApi(authority = { error("unused") }, etcd = { broken })
                    trust.revocations().shouldBeInstanceOf<AuthorityRevocationsResponse.NotFound>()
                }
            }
        }

        test("keep publishing through etcd that fails in parts") {
            val root = rootOf()
            withMemoryEtcd { etcd ->
                etcd.withClient { broken ->
                    val repository = EtcdRepository(client = broken, crypto = root.crypto)
                    val ca = CertificateAuthority(
                        crypto = root.crypto,
                        certificate = root.certificate,
                        signer = root.signer,
                        repository = repository,
                    )
                    val configuration = configurationOf(root)
                    val publisher = Publisher(
                        client = broken,
                        authority = ca,
                        configuration = configuration,
                        timeSource = TimeSource.Monotonic,
                    )
                    coroutineScope {
                        broken.failing = setOf("txn")
                        val running = launch { publisher.run() }
                        delay(phase)
                        broken.failing = setOf("range")
                        delay(phase)
                        broken.failing = setOf(CONFLICT)
                        delay(phase)
                        broken.failing = emptySet()
                        withTimeout(patience) {
                            while (broken.kv
                                    .get(Paths.crl)
                                    .kvs
                                    .isEmpty()
                            ) {
                                delay(poll)
                            }
                        }
                        running.cancel()
                    }
                }
            }
        }
    }

    context("an answer of an authority") {
        test("is malformed when its certificate names no SPIFFE id or its authorities cannot be read") {
            val root = rootOf()
            val requests = Requests(crypto = root.crypto, keyType = KeyType.P256)
            val prepared = requests.prepare()
            val ca = CertificateAuthority(
                crypto = root.crypto,
                certificate = root.certificate,
                signer = root.signer,
                repository = Unrecorded,
            )
            val unnamedRequest = IssuanceRequest(
                subject = distinguishedName { commonName("client.test") },
                publicKey = prepared.pair.publicKey,
                profile = CertificateProfile.TlsServer,
                names = listOf(GeneralName.Dns("client.test")),
                validity = 1.minutes,
            )
            val unnamed = ca.issue(unnamedRequest).value()
            val subject = TrustDomain.of(TRUST_DOMAIN).idOf(SERVICE, ORDERS)
            val namedRequest = IssuanceRequest(
                subject = distinguishedName { },
                publicKey = prepared.pair.publicKey,
                profile = CertificateProfile.SpiffeSvid,
                names = listOf(subject.toGeneralName()),
                validity = 1.minutes,
            )
            val named = ca.issue(namedRequest).value()
            val anchor = textOf(root.certificate)
            val answers = listOf(
                AuthorityIssued(certificates = listOf(textOf(unnamed)), authorities = listOf(anchor), sequence = 0L),
                AuthorityIssued(certificates = listOf(textOf(named)), authorities = listOf("AQID"), sequence = 0L),
            )
            answers.forEach { issued ->
                val checked2 = requests
                    .renewed(
                        prepared,
                        AuthorityRenewResult.Ok(issued, Headers.Empty),
                    )
                checked2.failureOrNull() shouldBe EnrollmentFailure.Malformed
            }
            val accepted = AuthorityIssued(
                certificates = listOf(textOf(named)),
                authorities = listOf(anchor),
                sequence = 0L,
            )
            val checked1 = requests
                .renewed(
                    prepared,
                    AuthorityRenewResult.Ok(accepted, Headers.Empty),
                )
            checked1
                .value()
                .subject shouldBe subject
            SecretText.of("x").length shouldBe 1
            Duration.ZERO shouldBe Duration.ZERO
        }
    }
})
