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

import com.davils.konnect.core.port.Port
import com.davils.kore.core.validation.violation.ViolationCode
import com.davils.kortex.authority.fixture.ORDERS
import com.davils.kortex.authority.fixture.Root
import com.davils.kortex.authority.fixture.SERVICE
import com.davils.kortex.authority.fixture.TRUST_DOMAIN
import com.davils.kortex.authority.fixture.intermediateOf
import com.davils.kortex.authority.fixture.rootOf
import com.davils.krypt.core.SecretText
import com.davils.krypt.core.algorithm.KeyType
import com.davils.krypt.spiffe.TrustDomain
import com.davils.krypt.x509.name.GeneralName
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.milliseconds

private const val HANDED_OVER: String = "0011223344556677.handed"
private const val CERTIFICATE: String = "certificate"
private const val SIGNER: String = "signer"
private const val TRUST_DOMAIN_PATH: String = "trustDomain"
private const val OTHER_DOMAIN: String = "other.test"

private fun AuthorityBuilder.refusals(): List<Pair<String, ViolationCode>> =
    validate().errors.map { violation -> violation.path.toString() to violation.code }

private fun EnrollmentBuilder.refusals(): List<String> = validate().errors.map { violation ->
    violation.path.toString()
}

class ConfigurationTest : FunSpec({
    context("the description of an authority") {
        test("needs its primitives, its certificate, a signer of its key and a trust domain") {
            val empty = AuthorityBuilder().refusals()
            empty.map { refusal -> refusal.first } shouldContainExactlyInAnyOrder listOf(
                "crypto",
                TRUST_DOMAIN_PATH,
                CERTIFICATE,
            )
            val root = rootOf()
            val other = rootOf(name = "other")
            val mismatched = AuthorityBuilder()
            mismatched.crypto = root.crypto
            mismatched.certificate = root.certificate
            mismatched.signer = other.signer
            mismatched.trustDomain = TRUST_DOMAIN
            mismatched.refusals() shouldBe listOf(SIGNER to ViolationCodes.MISMATCH)
            val subject = TrustDomain.of(TRUST_DOMAIN).idOf(SERVICE, ORDERS)
            val leaf = ownIdentity(
                crypto = root.crypto,
                certificate = root.certificate,
                signer = root.signer,
                subject = subject,
            )
            val unsigned = AuthorityBuilder()
            unsigned.crypto = root.crypto
            unsigned.certificate = leaf.certificate
            unsigned.trustDomain = TRUST_DOMAIN
            unsigned.refusals() shouldBe listOf(
                "certificate" to ViolationCodes.MISMATCH,
                SIGNER to ViolationCodes.MISMATCH,
            )
        }

        test("takes in a federation only the intermediate its root signed for its trust domain alone") {
            val root = rootOf(name = "federation")
            val builderOf = { cell: Root ->
                val builder = AuthorityBuilder()
                builder.crypto = cell.crypto
                builder.certificate = cell.certificate
                builder.signer = cell.signer
                builder.trustDomain = TRUST_DOMAIN
                builder.federationRoot = root.certificate
                builder
            }
            val federated = { cell: Root -> builderOf(cell).refusals() }
            builderOf(root.intermediateOf()).build().federationRoot shouldBe root.certificate
            val refusal = listOf("federationRoot" to ViolationCodes.FEDERATION_CONSTRAINT)
            federated(root.intermediateOf(permitted = listOf(GeneralName.Uri(OTHER_DOMAIN)))) shouldBe refusal
            val excluding = root.intermediateOf(
                permitted = emptyList(),
                excluded = listOf(GeneralName.Uri(OTHER_DOMAIN)),
            )
            federated(excluding) shouldBe refusal
            val wider = listOf(GeneralName.Uri(TRUST_DOMAIN), GeneralName.Uri(OTHER_DOMAIN))
            federated(root.intermediateOf(permitted = wider)) shouldBe refusal
            federated(root.intermediateOf(pathLength = 1)) shouldBe refusal
            federated(rootOf(name = "elsewhere").intermediateOf()) shouldBe refusal
            val nameless = builderOf(root.intermediateOf())
            nameless.trustDomain = ""
            nameless.refusals() shouldBe listOf(TRUST_DOMAIN_PATH to ViolationCodes.MISSING) + refusal
        }

        test("refuses every duration out of its range, at the limits and past them") {
            val root = rootOf()

            fun described(configure: AuthorityBuilder.() -> Unit): List<String> {
                val builder = AuthorityBuilder()
                builder.crypto = root.crypto
                builder.certificate = root.certificate
                builder.signer = root.signer
                builder.trustDomain = TRUST_DOMAIN
                builder.configure()
                return builder.refusals().map { refusal -> refusal.first }
            }
            described {
                validity = AuthorityBuilder.MAX_VALIDITY
                tokenTtl = AuthorityBuilder.MAX_TOKEN_TTL
                crlInterval = AuthorityBuilder.MAX_CRL_INTERVAL
                crlValidity = AuthorityBuilder.MAX_CRL_INTERVAL + 1.milliseconds
                leadership = AuthorityBuilder.MAX_LEADERSHIP
            } shouldBe emptyList()
            described {
                validity = AuthorityBuilder.MAX_VALIDITY + 1.milliseconds
                tokenTtl = AuthorityBuilder.MAX_TOKEN_TTL + 1.milliseconds
                crlInterval = AuthorityBuilder.MAX_CRL_INTERVAL + 1.milliseconds
                leadership = AuthorityBuilder.MAX_LEADERSHIP + 1.milliseconds
                bundleSequence = -1L
            } shouldContainExactlyInAnyOrder listOf(
                "validity",
                "tokenTtl",
                "crlInterval",
                "crlValidity",
                "leadership",
                "bundleSequence",
            )
            described {
                validity = Duration.ZERO
                tokenTtl = Duration.ZERO
                crlInterval = Duration.ZERO
                leadership = Duration.ZERO
            } shouldContainExactlyInAnyOrder listOf("validity", "tokenTtl", "crlInterval", "leadership")
        }

        test("hands out what it describes, never its signer in its text, and refuses every change once evaluated") {
            val root = rootOf()
            val builder = AuthorityBuilder()
            builder.crypto = root.crypto
            builder.certificate = root.certificate
            builder.signer = root.signer
            builder.trustDomain = TRUST_DOMAIN
            builder.record(root.certificate)
            builder.anchors = listOf(root.certificate)
            builder.intermediates = emptyList()
            listOf(
                builder.crypto,
                builder.certificate,
                builder.signer,
            ) shouldBe listOf(root.crypto, root.certificate, root.signer)
            listOf(AuthorityBuilder.DEFAULT_CRL_INTERVAL, AuthorityBuilder.DEFAULT_LEADERSHIP) shouldBe
                listOf(builder.crlInterval, builder.leadership)
            val configuration = builder.build()
            configuration.anchors shouldBe listOf(root.certificate)
            configuration.recorded shouldBe listOf(root.certificate)
            configuration.trustDomain shouldBe TrustDomain.of(TRUST_DOMAIN)
            configuration.toString() shouldNotContain SIGNER
            listOf(configuration.intermediates, configuration.tokenTtl, configuration.crlValidity) shouldBe
                listOf(emptyList<Any>(), AuthorityBuilder.DEFAULT_TOKEN_TTL, AuthorityBuilder.DEFAULT_CRL_VALIDITY)
            shouldThrow<IllegalStateException> { builder.crypto = null }
            shouldThrow<IllegalStateException> { builder.certificate = null }
            shouldThrow<IllegalStateException> { builder.signer = null }
            shouldThrow<IllegalStateException> { builder.trustDomain = "" }
            shouldThrow<IllegalStateException> { builder.anchors = emptyList() }
            shouldThrow<IllegalStateException> { builder.intermediates = emptyList() }
            shouldThrow<IllegalStateException> { builder.validity = Duration.ZERO }
            shouldThrow<IllegalStateException> { builder.tokenTtl = Duration.ZERO }
            shouldThrow<IllegalStateException> { builder.crlInterval = Duration.ZERO }
            shouldThrow<IllegalStateException> { builder.crlValidity = Duration.ZERO }
            shouldThrow<IllegalStateException> { builder.leadership = Duration.ZERO }
            shouldThrow<IllegalStateException> { builder.record(root.certificate) }
        }

        test("names its own identity before its store exists, for its trust domain only") {
            val root = rootOf()
            val subject = TrustDomain.of(TRUST_DOMAIN).idOf(SERVICE, ORDERS)
            val own = ownIdentity(
                crypto = root.crypto,
                certificate = root.certificate,
                signer = root.signer,
                subject = subject,
            )
            own.certificate.issuer shouldBe root.certificate.subject
            shouldThrow<IllegalStateException> {
                ownIdentity(
                    crypto = root.crypto,
                    certificate = root.certificate,
                    signer = root.signer,
                    subject = subject,
                    validity = 2.days,
                )
            }
        }
    }

    context("the description of an enrollment") {
        test("needs the authority, the trust domain, the anchors and the token") {
            EnrollmentBuilder().refusals() shouldContainExactlyInAnyOrder listOf(
                "host",
                TRUST_DOMAIN_PATH,
                "anchors",
                "token",
            )
            val blank = EnrollmentBuilder()
            blank.port = Port(0)
            blank.service = " "
            blank.refusals() shouldContainExactlyInAnyOrder listOf(
                "host",
                "port",
                "service",
                TRUST_DOMAIN_PATH,
                "anchors",
                "token",
            )
        }

        test("hands out what it describes, never its token in its text, and refuses every change once evaluated") {
            val root = rootOf()
            val builder = EnrollmentBuilder()
            builder.host = "authority.local"
            builder.trustDomain = TRUST_DOMAIN
            builder.anchors = listOf(root.certificate)
            builder.token = SecretText.of(HANDED_OVER)
            builder.keyType = KeyType.P256
            builder.token?.length shouldBe HANDED_OVER.length
            val configuration = builder.build()
            listOf(
                configuration.port,
                configuration.service,
            ) shouldBe listOf(EnrollmentBuilder.DEFAULT_PORT, EnrollmentBuilder.DEFAULT_SERVICE)
            configuration.keyType shouldBe KeyType.P256
            configuration.toString() shouldContain "authority.local"
            configuration.toString() shouldNotContain HANDED_OVER
            shouldThrow<IllegalStateException> { builder.host = "" }
            shouldThrow<IllegalStateException> { builder.port = Port(1) }
            shouldThrow<IllegalStateException> { builder.service = "" }
            shouldThrow<IllegalStateException> { builder.trustDomain = "" }
            shouldThrow<IllegalStateException> { builder.anchors = emptyList() }
            shouldThrow<IllegalStateException> { builder.token = null }
            shouldThrow<IllegalStateException> { builder.keyType = KeyType.P256 }
        }
    }

    context("the failures") {
        test("name themselves") {
            val authority = listOf(
                AuthorityFailure.InvalidRequest,
                AuthorityFailure.InvalidToken,
                AuthorityFailure.Denied,
                AuthorityFailure.InvalidTtl,
                AuthorityFailure.NotRevocable,
                AuthorityFailure.Unavailable,
            )
            authority.map(AuthorityFailure::toString) shouldBe
                listOf("InvalidRequest", "InvalidToken", "Denied", "InvalidTtl", "NotRevocable", "Unavailable")
            val enrollment = listOf(
                EnrollmentFailure.Refused,
                EnrollmentFailure.Denied,
                EnrollmentFailure.Unreachable,
                EnrollmentFailure.Unavailable,
                EnrollmentFailure.Malformed,
            )
            enrollment.map(
                EnrollmentFailure::toString,
            ) shouldBe listOf("Refused", "Denied", "Unreachable", "Unavailable", "Malformed")
        }
    }
})
