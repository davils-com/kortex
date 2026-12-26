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

@file:OptIn(DavilsInternal::class, ExperimentalCoroutinesApi::class)

package com.davils.kortex.agent.internal

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.agent.MeshCredentials
import com.davils.kortex.fixture.pki.TestPki
import com.davils.kortex.network.enrollment.Enrolled
import com.davils.kortex.network.enrollment.EnrollmentFailure
import com.davils.kortex.network.enrollment.MeshHandshake
import com.davils.kortex.network.enrollment.MeshKeyTypes
import com.davils.kortex.network.enrollment.TrustAnchors
import com.davils.krypt.core.algorithm.KeyType
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.x509.Certificate
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

private const val ORDERS: String = "orders"
private const val REPORTS: String = "reports"
private const val SEQUENCE: Long = 7L

private suspend fun issuedBy(
    pki: TestPki,
    service: String = ORDERS,
    keyType: KeyType = KeyType.P256,
    anchors: List<Certificate> = listOf(pki.certificate),
    sequence: Long = SEQUENCE,
): Enrolled = Enrolled(
    identity = pki.svid(service, keyType),
    subject = pki.idOf(service),
    anchors = anchors,
    sequence = sequence,
)

private suspend fun checked(
    credentials: MeshCredentials,
    issued: Enrolled,
    isRecovered: Boolean = false,
    clock: Clock = Clock.System,
): Outcome<Fresh, EnrollmentFailure> {
    val acceptance = Acceptance(crypto = Crypto(), credentials = credentials, clock = clock)
    return acceptance.checked(issued = Outcome.Success(issued), isRecovered = isRecovered)
}

private fun MeshCredentials.take(checked: Outcome<Fresh, EnrollmentFailure>) {
    rotate(checkNotNull(checked.getOrNull()) { "Expected a certificate to put into use, got $checked" })
}

private fun MeshCredentials.connectsTo(other: MeshCredentials): Boolean =
    MeshHandshake.succeeds(client = client, server = other.server)

private fun MeshCredentials.trusted(): List<Certificate> = server.trustManager.anchors.mapNotNull { it.certificate }

private fun TestScope.behind(certificate: Certificate, lag: Duration): Clock = object : Clock {
    override fun now(): Instant = certificate.notBefore - lag + currentTime.milliseconds
}

class AcceptanceTest : FunSpec({
    context("a renewed certificate") {
        test("is put into use with every allowed type of key and serves new connections") {
            val pki = TestPki.create()
            val peer = MeshCredentials.of(Crypto(), issuedBy(pki, REPORTS))
            MeshKeyTypes.allowed.forEach { keyType ->
                val credentials = MeshCredentials.of(Crypto(), issuedBy(pki))
                val renewed = issuedBy(pki, keyType = keyType)
                credentials.take(checked(credentials, renewed))
                credentials.current shouldBe renewed
                credentials.connectsTo(peer) shouldBe true
                peer.connectsTo(credentials) shouldBe true
            }
        }

        test("is refused when no handshake succeeds with its key") {
            val pki = TestPki.create()
            val credentials = MeshCredentials.of(Crypto(), issuedBy(pki))
            val renewed = issuedBy(pki, keyType = KeyType.MlDsa65)
            checked(credentials, renewed).failureOrNull() shouldBe EnrollmentFailure.Unusable
        }

        test("is refused when it names another service or does not lead to the anchors that came with it") {
            val pki = TestPki.create()
            val foreign = TestPki.create()
            val credentials = MeshCredentials.of(Crypto(), issuedBy(pki))
            val refused = listOf(
                issuedBy(pki, service = REPORTS),
                issuedBy(foreign, anchors = listOf(pki.certificate)),
                issuedBy(pki, anchors = emptyList()),
            )
            refused.forEach { issued ->
                checked(credentials, issued).failureOrNull() shouldBe EnrollmentFailure.Unusable
            }
        }

        test("replaces the root of the mesh together with its anchors") {
            val pki = TestPki.create()
            val next = TestPki.create()
            val credentials = MeshCredentials.of(Crypto(), issuedBy(pki))
            credentials.take(checked(credentials, issuedBy(next, sequence = SEQUENCE + 1)))
            credentials.trusted() shouldContainExactly listOf(next.certificate)
            credentials.sequence shouldBe SEQUENCE + 1
        }

        test("that is not valid yet by the clock of the service is held until it is") {
            val pki = TestPki.create()
            val credentials = MeshCredentials.of(Crypto(), issuedBy(pki))
            val renewed = issuedBy(pki)
            runTest {
                val clock = behind(certificate = renewed.identity.certificate, lag = 10.minutes)
                checked(credentials, renewed, clock = clock).getOrNull()?.enrolled shouldBe renewed
                currentTime shouldBe 10.minutes.inWholeMilliseconds
            }
        }

        test("that expired by the clock of the service is refused at once") {
            val pki = TestPki.create()
            val credentials = MeshCredentials.of(Crypto(), issuedBy(pki))
            val renewed = issuedBy(pki)
            runTest {
                val clock = behind(certificate = renewed.identity.certificate, lag = -24.hours)
                checked(credentials, renewed, clock = clock).failureOrNull() shouldBe EnrollmentFailure.Unusable
                currentTime shouldBe 0L
            }
        }
    }

    context("an answer of a foreign service in place of the authority") {
        test("with a foreign root and the highest version changes nothing and locks out no later bundle") {
            val pki = TestPki.create()
            val foreign = TestPki.create()
            val next = TestPki.create()
            val credentials = MeshCredentials.of(Crypto(), issuedBy(pki))
            val answer = issuedBy(foreign, sequence = Long.MAX_VALUE)
            checked(credentials, answer).failureOrNull() shouldBe EnrollmentFailure.Unusable
            val added = listOf(pki.certificate, foreign.certificate)
            credentials.refresh(TrustAnchors(anchors = added, sequence = Long.MAX_VALUE))
            credentials.trusted() shouldContainExactly listOf(pki.certificate)
            val rotated = listOf(pki.certificate, next.certificate)
            credentials.refresh(TrustAnchors(anchors = rotated, sequence = SEQUENCE + 1))
            credentials.trusted() shouldContainExactly rotated
        }

        test("is undone by a new enrollment, whatever version its anchors have") {
            val pki = TestPki.create()
            val foreign = TestPki.create()
            val credentials = MeshCredentials.of(Crypto(), issuedBy(pki))
            credentials.take(checked(credentials, issuedBy(foreign, sequence = SEQUENCE + 2)))
            val enrolled = issuedBy(pki, sequence = SEQUENCE + 1)
            checked(credentials, enrolled).failureOrNull() shouldBe EnrollmentFailure.Unusable
            credentials.take(checked(credentials, enrolled, isRecovered = true))
            credentials.trusted() shouldContainExactly listOf(pki.certificate)
            credentials.sequence shouldBe SEQUENCE + 1
        }
    }

    context("the clients of a federated mesh") {
        test("reach its services but never its control plane or authority") {
            val pki = TestPki.create()
            val partner = TestPki.create("partner.test")
            val credentials = MeshCredentials.of(Crypto(), issuedBy(pki))
            credentials.federate(mapOf(partner.trustDomain to listOf(partner.certificate)))
            val reached = listOf(REPORTS, "authority", "control-plane").filter { service ->
                val other = MeshCredentials.of(Crypto(), issuedBy(partner, service))
                other.federate(mapOf(pki.trustDomain to listOf(pki.certificate)))
                credentials.connectsTo(other)
            }
            reached shouldBe listOf(REPORTS)
        }
    }
})
