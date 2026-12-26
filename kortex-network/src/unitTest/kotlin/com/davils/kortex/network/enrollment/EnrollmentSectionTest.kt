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

import com.davils.knot.environment.environment
import com.davils.konfig.core.resolve.Resolution
import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.core.configuration.Configured
import com.davils.kortex.core.configuration.SectionFailure
import com.davils.kortex.fixture.configuration.MemoryMaterials
import com.davils.kortex.fixture.configuration.checkRoundTrips
import com.davils.kortex.fixture.configuration.resolutionOf
import com.davils.kortex.fixture.configuration.valueOf
import com.davils.kortex.fixture.configuration.yamlOf
import com.davils.kortex.fixture.pki.TestPki
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeInstanceOf

private const val ANCHOR: String = "mesh/root.pem"
private const val HOST: String = "control-plane.internal"
private const val PORT: Int = 19_444
private const val TICKET: String = "ticket-for-tests"
private const val VARIABLE: String = "MESH_TICKET"
private const val HOST_LINE: String = "hosts: [$HOST]"
private const val DOMAIN_LINE: String = "trustDomain: ${TestPki.TRUST_DOMAIN}"
private const val ANCHORS_LINE: String = "anchors: [$ANCHOR]"
private const val TOKEN_LINE: String = "token: \${env:$VARIABLE}"

private val variables = environment { variable(name = VARIABLE, value = TICKET) }

private suspend fun modelOf(vararg lines: String): EnrollmentModel =
    EnrollmentSection.definition.valueOf(yamlOf(*lines), variables)

class EnrollmentSectionTest : FunSpec({
    context("the section enrollment") {
        test("describes where the authority is, what proves it and the token, and shows the token nowhere") {
            val pki = TestPki.create()
            val materials = MemoryMaterials()
            materials.anchor(name = ANCHOR, anchor = pki.anchor)
            val model = modelOf(HOST_LINE, "port: $PORT", "service: issuer", DOMAIN_LINE, ANCHORS_LINE, TOKEN_LINE)
            model.toString() shouldBe
                """EnrollmentModel(hosts=["$HOST"], port=$PORT, service="issuer", trustDomain="${TestPki.TRUST_DOMAIN}")"""
            val prepared = EnrollmentSection.prepare(model, materials.materials())
            val success = prepared.shouldBeInstanceOf<Outcome.Success<Configured<EnrollmentBuilder>>>()
            val builder = EnrollmentBuilder()
            success.value.applyTo(builder)
            val configuration = builder.build()
            configuration.hosts shouldBe listOf(HOST)
            configuration.port.value shouldBe PORT
            configuration.service shouldBe "issuer"
            configuration.anchors shouldBe listOf(pki.anchor.certificate)
            configuration.trustDomainOrThrow().name shouldBe TestPki.TRUST_DOMAIN
            configuration.tokenOrThrow().reveal { chars -> String(chars) } shouldBe TICKET
            configuration.toString() shouldNotContain TICKET
        }

        test("takes the port and the service of the authority by default") {
            val model = modelOf(HOST_LINE, DOMAIN_LINE, ANCHORS_LINE, TOKEN_LINE)
            model.port shouldBe EnrollmentBuilder.DEFAULT_PORT.value
            model.service shouldBe EnrollmentBuilder.DEFAULT_SERVICE
        }

        test("reports an anchor that cannot be loaded at its place") {
            val model = modelOf(HOST_LINE, DOMAIN_LINE, ANCHORS_LINE, TOKEN_LINE)
            val prepared = EnrollmentSection.prepare(model, MemoryMaterials().materials())
            val failure = prepared.shouldBeInstanceOf<Outcome.Failure<SectionFailure>>().failure
            failure.toString().contains("/anchors") shouldBe true
        }

        test("refuses everything an enrollment needs and does not find, at once") {
            val text = yamlOf("port: 0", "service: ' '", "trustDomain: 'NOT a domain'")
            val resolution = EnrollmentSection.definition.resolutionOf(text)
            val rejected = resolution.shouldBeInstanceOf<Resolution.Rejected>()
            val errors = rejected.diagnostics.filter { diagnostic -> diagnostic.isError }
            errors.map { diagnostic -> diagnostic.code }.shouldContainExactlyInAnyOrder(
                ViolationCodes.MISSING,
                ViolationCodes.INVALID_PORT,
                ViolationCodes.MISSING,
                ViolationCodes.INVALID_TRUST_DOMAIN,
                ViolationCodes.MISSING,
                ViolationCodes.MISSING,
            )
        }

        test("refuses a host that is more than a host and a port out of range") {
            val text = yamlOf("port: 65536", "hosts: ['user@$HOST']", DOMAIN_LINE, ANCHORS_LINE, TOKEN_LINE)
            val resolution = EnrollmentSection.definition.resolutionOf(text, variables)
            val rejected = resolution.shouldBeInstanceOf<Resolution.Rejected>()
            val errors = rejected.diagnostics.filter { diagnostic -> diagnostic.isError }
            errors.map { diagnostic -> diagnostic.code }.shouldContainExactlyInAnyOrder(
                ViolationCodes.MISSING,
                ViolationCodes.INVALID_PORT,
            )
        }

        test("leaves a token the model lacks to the check of the enrollment") {
            val pki = TestPki.create()
            val materials = MemoryMaterials()
            materials.anchor(name = ANCHOR, anchor = pki.anchor)
            val model = EnrollmentModel(
                hostNames = listOf(HOST),
                trustDomain = TestPki.TRUST_DOMAIN,
                anchorNames = listOf(ANCHOR),
            )
            val prepared = EnrollmentSection.prepare(model, materials.materials())
            val builder = EnrollmentBuilder()
            prepared.shouldBeInstanceOf<Outcome.Success<Configured<EnrollmentBuilder>>>().value.applyTo(builder)
            builder.validate().errors.map { violation -> violation.path.toString() } shouldBe listOf("token")
        }

        test("refuses more hosts than an enrollment asks") {
            val many = List(EnrollmentBuilder.MAX_HOSTS + 1) { index -> "authority-$index" }
            val text = yamlOf("hosts: $many", DOMAIN_LINE, ANCHORS_LINE, TOKEN_LINE)
            val resolution = EnrollmentSection.definition.resolutionOf(text, variables)
            val rejected = resolution.shouldBeInstanceOf<Resolution.Rejected>()
            val errors = rejected.diagnostics.filter { diagnostic -> diagnostic.isError }
            errors.map { diagnostic -> diagnostic.code } shouldBe listOf(ViolationCodes.OUT_OF_RANGE)
        }

        test("reads and writes every field but the token, which stays a reference") {
            val full = EnrollmentModel(
                hostNames = listOf(HOST),
                port = PORT,
                service = "issuer",
                trustDomain = TestPki.TRUST_DOMAIN,
                anchorNames = listOf(ANCHOR),
            )
            checkRoundTrips(EnrollmentModel.serializer(), empty = EnrollmentModel(), full = full)
        }

        test("compares by what it says") {
            val model = modelOf(HOST_LINE, DOMAIN_LINE, ANCHORS_LINE, TOKEN_LINE)
            val same = modelOf(HOST_LINE, DOMAIN_LINE, ANCHORS_LINE, TOKEN_LINE)
            val other = modelOf("hosts: [elsewhere.internal]", DOMAIN_LINE, ANCHORS_LINE, TOKEN_LINE)
            model shouldBe same
            model.hashCode() shouldBe same.hashCode()
            model shouldNotBe other
            model.equals(HOST) shouldBe false
        }
    }
})
