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

import com.davils.kore.core.validation.violation.ViolationCode
import com.davils.kortex.controlplane.authority.fixture.ORDERS
import com.davils.kortex.controlplane.authority.fixture.Root
import com.davils.kortex.controlplane.authority.fixture.SERVICE
import com.davils.kortex.controlplane.authority.fixture.TRUST_DOMAIN
import com.davils.kortex.controlplane.authority.fixture.intermediateOf
import com.davils.kortex.controlplane.authority.fixture.rootOf
import com.davils.krypt.core.algorithm.KeyType
import com.davils.krypt.spiffe.TrustDomain
import com.davils.krypt.x509.name.GeneralName
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.milliseconds

private const val CERTIFICATE: String = "certificate"
private const val SIGNER: String = "signer"
private const val TRUST_DOMAIN_PATH: String = "trustDomain"
private const val OTHER_DOMAIN: String = "other.test"

private fun AuthorityBuilder.refusals(): List<Pair<String, ViolationCode>> =
    validate().errors.map { violation -> violation.path.toString() to violation.code }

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

        test("names as admins only SPIFFE ids of its trust domain, and none by default") {
            val root = rootOf()
            val builderOf = { admins: List<String> ->
                val builder = AuthorityBuilder()
                builder.crypto = root.crypto
                builder.certificate = root.certificate
                builder.signer = root.signer
                builder.trustDomain = TRUST_DOMAIN
                admins.forEach { admin -> builder.admin(admin) }
                builder
            }
            val operator = "spiffe://$TRUST_DOMAIN/service/operator"
            builderOf(emptyList()).build().admins shouldBe emptySet()
            builderOf(listOf(operator)).build().admins shouldBe setOf(operator)
            val refusal = listOf("admins" to ViolationCodes.MISMATCH)
            builderOf(listOf("spiffe://$OTHER_DOMAIN/service/operator")).refusals() shouldBe refusal
            builderOf(listOf(operator, "operator")).refusals() shouldBe refusal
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
                maxCertificates = 0
            } shouldContainExactlyInAnyOrder listOf(
                "validity",
                "tokenTtl",
                "crlInterval",
                "crlValidity",
                "leadership",
                "bundleSequence",
                "maxCertificates",
            )
            described {
                validity = Duration.ZERO
                tokenTtl = Duration.ZERO
                crlInterval = Duration.ZERO
                leadership = Duration.ZERO
            } shouldContainExactlyInAnyOrder listOf("validity", "tokenTtl", "crlInterval", "leadership")
            described { crlValidity = AuthorityBuilder.MAX_CRL_VALIDITY } shouldBe emptyList()
            described { crlValidity = Duration.INFINITE } shouldBe listOf("crlValidity")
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

        test("trusts at most as many authorities as an agent takes") {
            val root = rootOf()
            val builderOf = { count: Int ->
                val builder = AuthorityBuilder()
                builder.crypto = root.crypto
                builder.certificate = root.certificate
                builder.signer = root.signer
                builder.trustDomain = TRUST_DOMAIN
                builder.anchors = List(count) { root.certificate }
                builder
            }
            builderOf(AuthorityBuilder.MAX_ANCHORS).build().anchors.size shouldBe AuthorityBuilder.MAX_ANCHORS
            val refusal = listOf("anchors" to ViolationCodes.OUT_OF_RANGE)
            builderOf(AuthorityBuilder.MAX_ANCHORS + 1).refusals() shouldBe refusal
        }

        test("hands the authorities between its own identity and the anchors out with it") {
            val cell = rootOf().intermediateOf()
            val own = ownIdentity(
                crypto = cell.crypto,
                certificate = cell.certificate,
                signer = cell.signer,
                subject = TrustDomain.of(TRUST_DOMAIN).idOf(SERVICE, ORDERS),
                chain = listOf(cell.certificate),
            )
            own.chain shouldBe listOf(own.certificate, cell.certificate)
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
            shouldThrow<IllegalArgumentException> {
                ownIdentity(
                    crypto = root.crypto,
                    certificate = root.certificate,
                    signer = root.signer,
                    subject = subject,
                    keyType = KeyType.MlDsa65,
                )
            }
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
        }
    }

    context("the events of the certificates") {
        test("name the service and what happened, also without a caller") {
            val subject = TrustDomain.of(TRUST_DOMAIN).idOf("service", ORDERS)
            AuthorityEvent.JoinTokenCreated(id = "0011", subject = subject, by = null).toString() shouldBe
                "JoinTokenCreated(0011, $subject, by=)"
            AuthorityEvent.CertificateLimitReached(subject = subject, limit = 2).toString() shouldBe
                "CertificateLimitReached($subject, limit=2)"
        }
    }
})
