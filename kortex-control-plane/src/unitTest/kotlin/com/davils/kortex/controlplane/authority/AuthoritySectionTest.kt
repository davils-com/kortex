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

import com.davils.konfig.core.resolve.Resolution
import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.controlplane.authority.fixture.TRUST_DOMAIN
import com.davils.kortex.controlplane.authority.fixture.rootOf
import com.davils.kortex.controlplane.fixture.OPERATOR
import com.davils.kortex.core.configuration.Configured
import com.davils.kortex.core.configuration.SectionFailure
import com.davils.kortex.core.configuration.SectionProblem
import com.davils.kortex.fixture.configuration.MemoryMaterials
import com.davils.kortex.fixture.configuration.checkRoundTrips
import com.davils.kortex.fixture.configuration.resolutionOf
import com.davils.kortex.fixture.configuration.valueOf
import com.davils.kortex.fixture.configuration.yamlOf
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val CERTIFICATE: String = "authority/ca.pem"
private const val ANCHOR: String = "authority/root.pem"
private const val DOMAIN_LINE: String = "trustDomain: $TRUST_DOMAIN"
private const val CERTIFICATE_LINE: String = "certificate: $CERTIFICATE"
private const val MOST_CERTIFICATES: Int = 3
private const val SHORT_DURATIONS: Int = 4

class AuthoritySectionTest : FunSpec({
    context("the section authority") {
        test("configures the authority with its certificate, its anchors and the lifetimes of the text") {
            val root = rootOf()
            val source = MemoryMaterials(root.crypto)
            source.certificate(name = CERTIFICATE, certificate = root.certificate)
            source.certificate(name = ANCHOR, certificate = root.certificate)
            val text = yamlOf(
                DOMAIN_LINE,
                CERTIFICATE_LINE,
                "anchors: [$ANCHOR]",
                "validity: 30m",
                "tokenTtl: 10m",
                "crlInterval: 15m",
                "crlValidity: 2h",
                "leadership: 5s",
                "admins: [$OPERATOR]",
                "maxCertificates: $MOST_CERTIFICATES",
            )
            val model = AuthoritySection.definition.valueOf(text)
            val prepared = AuthoritySection.prepare(model, source.materials())
            val configured = prepared.shouldBeInstanceOf<Outcome.Success<Configured<AuthorityBuilder>>>().value
            val builder = AuthorityBuilder()
            configured.applyTo(builder)
            builder.signer = root.signer
            val configuration = builder.build()
            configuration.trustDomain?.name shouldBe TRUST_DOMAIN
            configuration.anchors shouldBe listOf(root.certificate)
            configuration.intermediates shouldBe emptyList()
            configuration.validity shouldBe 30.minutes
            configuration.tokenTtl shouldBe 10.minutes
            configuration.crlInterval shouldBe 15.minutes
            configuration.crlValidity shouldBe 2.hours
            configuration.leadership shouldBe 5.seconds
            configuration.admins shouldBe setOf(OPERATOR)
            configuration.maxCertificates shouldBe MOST_CERTIFICATES
        }

        test("reports every certificate it cannot load at its place") {
            val text = yamlOf(DOMAIN_LINE, CERTIFICATE_LINE, "anchors: [$ANCHOR]", "intermediates: [missing.pem]")
            val model = AuthoritySection.definition.valueOf(text)
            val failure = AuthoritySection.prepare(model, MemoryMaterials().materials())
            val problems = failure.shouldBeInstanceOf<Outcome.Failure<SectionFailure>>().failure.problems
            problems.map(SectionProblem::at) shouldBe listOf("/certificate", "/anchors", "/intermediates")
        }

        test("refuses a bad trust domain, a missing certificate and lifetimes out of their range") {
            val text = yamlOf(
                "trustDomain: Bad Domain",
                "validity: 2d",
                "tokenTtl: 2d",
                "crlInterval: 2d",
                "leadership: 2m",
                "bundleSequence: -1",
                "admins: [operator]",
            )
            val rejected = AuthoritySection.definition.resolutionOf(text).shouldBeInstanceOf<Resolution.Rejected>()
            val errors = rejected.diagnostics.filter { diagnostic -> diagnostic.isError }
            errors.map { diagnostic -> diagnostic.code } shouldContainExactlyInAnyOrder listOf(
                ViolationCodes.MISMATCH,
                ViolationCodes.MISMATCH,
                ViolationCodes.MISSING,
                ViolationCodes.OUT_OF_RANGE,
                ViolationCodes.OUT_OF_RANGE,
                ViolationCodes.OUT_OF_RANGE,
                ViolationCodes.OUT_OF_RANGE,
                ViolationCodes.OUT_OF_RANGE,
                ViolationCodes.OUT_OF_RANGE,
            )
            val short = yamlOf(
                DOMAIN_LINE,
                CERTIFICATE_LINE,
                "validity: 0s",
                "tokenTtl: 0s",
                "crlInterval: 0s",
                "leadership: 1s",
            )
            val refused = AuthoritySection.definition.resolutionOf(short).shouldBeInstanceOf<Resolution.Rejected>()
            refused.diagnostics.count { diagnostic -> diagnostic.isError } shouldBe SHORT_DURATIONS
            val barren = yamlOf(DOMAIN_LINE, CERTIFICATE_LINE, "maxCertificates: 0")
            AuthoritySection.definition.resolutionOf(barren).shouldBeInstanceOf<Resolution.Rejected>()
        }
    }

    context("the model of the section") {
        test("reads, writes and shows every field") {
            val model = AuthorityModel(
                trustDomain = TRUST_DOMAIN,
                certificate = CERTIFICATE,
                anchorNames = listOf(ANCHOR),
                intermediateNames = listOf(ANCHOR),
                validity = 30.minutes,
                tokenTtl = 10.minutes,
                crlInterval = 15.minutes,
                crlValidity = 2.hours,
                leadership = 5.seconds,
                adminIds = listOf(OPERATOR),
            )
            checkRoundTrips(AuthorityModel.serializer(), empty = AuthorityModel(), full = model)
            model.anchors shouldBe listOf(ANCHOR)
            model.intermediates shouldBe listOf(ANCHOR)
            model shouldNotBe TRUST_DOMAIN
            model.hashCode() shouldBe model.hashCode()
            model.toString() shouldContain "anchors=1, intermediates=1"
        }
    }
})
