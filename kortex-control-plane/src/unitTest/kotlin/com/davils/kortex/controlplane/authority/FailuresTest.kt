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
import com.davils.kortex.controlplane.authority.fixture.Parts
import com.davils.kortex.controlplane.authority.fixture.Root
import com.davils.kortex.controlplane.authority.fixture.TRUST_DOMAIN
import com.davils.kortex.controlplane.authority.fixture.rootOf
import com.davils.kortex.controlplane.authority.fixture.value
import com.davils.kortex.controlplane.authority.internal.api.CertificatesApi
import com.davils.kortex.controlplane.authority.internal.api.EnrollmentApi
import com.davils.kortex.controlplane.authority.internal.api.RevocationsApi
import com.davils.kortex.controlplane.authority.internal.issuance.CachedList
import com.davils.kortex.controlplane.authority.internal.issuance.Issuer
import com.davils.kortex.controlplane.authority.internal.issuance.Presented
import com.davils.kortex.controlplane.authority.internal.issuance.Publisher
import com.davils.kortex.controlplane.authority.internal.state.EtcdRepository
import com.davils.kortex.controlplane.authority.internal.state.Paths
import com.davils.kortex.controlplane.authority.internal.state.Tokens
import com.davils.kortex.fixture.etcd.BrokenEtcd
import com.davils.kortex.fixture.etcd.withClient
import com.davils.kortex.fixture.etcd.withMemoryEtcd
import com.davils.kortex.network.api.authority.model.AuthorityEnrollmentRequest
import com.davils.kortex.network.api.authority.model.AuthorityRenewalRequest
import com.davils.kortex.network.api.authority.operation.AuthorityEnrollResponse
import com.davils.kortex.network.api.authority.operation.AuthorityRenewResponse
import com.davils.kortex.network.api.authority.operation.AuthorityRevocationsResponse
import com.davils.krypt.asn1.DerInteger
import com.davils.krypt.authority.CertificateAuthority
import com.davils.krypt.authority.store.Revocation
import com.davils.krypt.core.algorithm.KeyType
import com.davils.krypt.spiffe.TrustDomain
import com.davils.krypt.x509.Certificates
import com.davils.krypt.x509.name.GeneralName
import com.davils.krypt.x509.request.CertificationRequests
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.encodeToByteString
import kotlin.io.encoding.Base64
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.time.TestTimeSource
import kotlin.time.TimeSource

private const val SPEC_TIMEOUT: Long = 60_000L
private const val NUMBERS: Int = 8
private const val REVOKED: Long = 5L
private const val PAGE: Int = 2

private val patience = 20.seconds
private val poll = 100.milliseconds
private val outage = 2_500.milliseconds

private suspend fun <R> withParts(block: suspend (Parts) -> R): R {
    val root = rootOf()
    return withMemoryEtcd { etcd -> etcd.withClient { broken -> partsOf(root, broken, block) } }
}

private suspend fun <R> partsOf(root: Root, broken: BrokenEtcd, block: suspend (Parts) -> R): R {
    val builder = AuthorityBuilder()
    builder.crypto = root.crypto
    builder.certificate = root.certificate
    builder.signer = root.signer
    builder.trustDomain = TRUST_DOMAIN
    builder.crlInterval = 1.seconds
    builder.leadership = 2.seconds
    val configuration = builder.build()
    val ca = CertificateAuthority(
        crypto = root.crypto,
        certificate = root.certificate,
        signer = root.signer,
        repository = EtcdRepository(client = broken, crypto = root.crypto),
    )
    val authority = IssuingAuthority(
        configuration = configuration,
        trustDomain = TrustDomain.of(TRUST_DOMAIN),
        authority = ca,
        issuer = Issuer(crypto = root.crypto, authority = ca, chain = emptyList(), validity = 1.seconds * 60),
        tokens = Tokens(client = broken, crypto = root.crypto, entropy = { System.nanoTime() }),
        presented = Presented(
            authority = ca,
            repository = EtcdRepository(client = broken, crypto = root.crypto),
        ),
    )
    return block(Parts(root = root, broken = broken, authority = authority, ca = ca))
}

class FailuresTest : FunSpec({
    timeout = SPEC_TIMEOUT

    context("an authority whose etcd fails") {
        test("leaves no lease of a join token behind when the call ends before etcd answers") {
            withParts { parts ->
                parts.broken.hanging = setOf("txn")
                withTimeoutOrNull(100.milliseconds) { parts.authority.token(ORDERS) } shouldBe null
                parts.broken.calls["grant"] shouldBe 1
                parts.broken.leases.leases() shouldBe emptyList()
            }
        }

        test("answers that it cannot act now, on every operation and every API") {
            withParts { parts ->
                val authority = parts.authority
                val crypto = parts.root.crypto
                val pair = crypto.keys.generate(KeyType.P256)
                val decoder = CertificationRequests(crypto)
                val request = decoder.create(crypto.signatures.signer(pair.privateKey)) { }
                val asked = Base64.encode(request.encoded.toByteArray())
                val token = authority.token(ORDERS).value()
                val text = token.text.reveal { chars -> String(chars) }
                parts.broken.isBroken = true
                authority.token(ORDERS).failureOrNull() shouldBe AuthorityFailure.Unavailable
                val subject = token.subject
                val checked2 = authority
                    .issue(
                        request = request,
                        subject = subject,
                    )
                checked2.failureOrNull() shouldBe AuthorityFailure.Unavailable
                authority.revoke(DerInteger.of(1L)).failureOrNull() shouldBe AuthorityFailure.Unavailable
                val enrollment = EnrollmentApi { authority }
                val unavailable = enrollment.enroll(
                    AuthorityEnrollmentRequest(token = text, request = asked),
                )
                unavailable.shouldBeInstanceOf<AuthorityEnrollResponse.ServiceUnavailable>()
                withPrincipal(principal(subject.text)) {
                    CertificatesApi { authority }.renew(AuthorityRenewalRequest(request = asked))
                }.shouldBeInstanceOf<AuthorityRenewResponse.ServiceUnavailable>()
                val repository = EtcdRepository(client = parts.broken, crypto = parts.root.crypto)
                shouldThrow<IllegalStateException> { repository.find(DerInteger.of(1L)) }
                parts.broken.isBroken = false
                val answered = enrollment.enroll(AuthorityEnrollmentRequest(token = text, request = asked))
                val body = answered.shouldBeInstanceOf<AuthorityEnrollResponse.Ok>().body
                val issued = Base64.decode(body.certificates.first())
                val certificates = Certificates(crypto)
                val leaf = certificates.decode(ByteString(issued)).value()
                val names = leaf.extensions.subjectAlternativeNames
                names shouldBe listOf(GeneralName.Uri(subject.text))
                withPrincipal(principal(subject.text)) {
                    CertificatesApi { authority }.renew(AuthorityRenewalRequest(request = "!!!!"))
                }.shouldBeInstanceOf<AuthorityRenewResponse.BadRequest>()
                val checked1 = CertificatesApi { authority }
                    .renew(
                        AuthorityRenewalRequest(request = "!!!!"),
                    )
                checked1.shouldBeInstanceOf<AuthorityRenewResponse.Forbidden>()
            }
        }

        test(
            "serves no revocation list before one is published, a read one for a few seconds and none while etcd fails",
        ) {
            withParts { parts ->
                val time = TestTimeSource()
                val list = CachedList(client = parts.broken, timeSource = time)
                val trust = RevocationsApi { list }
                trust.revocations().shouldBeInstanceOf<AuthorityRevocationsResponse.NotFound>()
                parts.broken.kv.put(key = Paths.crl, value = "list".encodeToByteString())
                trust.revocations().shouldBeInstanceOf<AuthorityRevocationsResponse.Ok>()
                parts.broken.isBroken = true
                trust.revocations().shouldBeInstanceOf<AuthorityRevocationsResponse.Ok>()
                time += CachedList.LIFETIME
                trust.revocations().shouldBeInstanceOf<AuthorityRevocationsResponse.ServiceUnavailable>()
                parts.broken.isBroken = false
            }
        }

        test("hands the leadership of the revocation lists to one member at a time and takes it back after an outage") {
            withParts { parts ->
                val configuration = parts.authority.configuration

                fun publisher() = Publisher(
                    client = parts.broken,
                    authority = parts.ca,
                    configuration = configuration,
                    timeSource = TimeSource.Monotonic,
                )

                suspend fun published(): Long {
                    val found = parts.broken.kv.get(Paths.crl)
                    return found.kvs.firstOrNull()?.modRevision ?: 0L
                }
                coroutineScope {
                    val running = listOf(launch { publisher().run() }, launch { publisher().run() })
                    withTimeout(patience) {
                        while (published() == 0L) delay(poll)
                    }
                    parts.broken.isBroken = true
                    delay(outage)
                    parts.broken.isBroken = false
                    val before = published()
                    withTimeout(patience) {
                        while (published() <= before) delay(poll)
                    }
                    running.forEach { job -> job.cancel() }
                }
            }
        }

        test("numbers its revocation lists without a gap or a repeat and pages through its revocations") {
            withParts { parts ->
                val repository = EtcdRepository(client = parts.broken, crypto = parts.root.crypto, pageSize = PAGE)
                val numbers = coroutineScope { (1..NUMBERS).map { async { repository.nextCrlNumber() } }.awaitAll() }
                numbers.sorted() shouldBe (1L..NUMBERS).toList()
                for (serial in 1L..REVOKED) {
                    repository.revoke(
                        Revocation(serialNumber = DerInteger.of(serial), revokedAt = Instant.fromEpochSeconds(1L)),
                    )
                }
                repository.revocations().size shouldBe REVOKED.toInt()
                val atBound = EtcdRepository(
                    client = parts.broken,
                    crypto = parts.root.crypto,
                    maxRevocations = REVOKED.toInt(),
                )
                atBound.revocations().size shouldBe REVOKED.toInt()
                val pastBound = EtcdRepository(
                    client = parts.broken,
                    crypto = parts.root.crypto,
                    maxRevocations = REVOKED.toInt() - 1,
                )
                shouldThrow<IllegalStateException> { pastBound.revocations() }
            }
        }
    }
})
