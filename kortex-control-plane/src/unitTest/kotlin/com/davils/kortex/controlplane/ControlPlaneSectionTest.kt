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

package com.davils.kortex.controlplane

import com.davils.konfig.core.resolve.Resolution
import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.core.configuration.Configured
import com.davils.kortex.fixture.configuration.MemoryMaterials
import com.davils.kortex.fixture.configuration.checkRoundTrips
import com.davils.kortex.fixture.configuration.resolutionOf
import com.davils.kortex.fixture.configuration.valueOf
import com.davils.kortex.fixture.configuration.yamlOf
import com.davils.kortex.fixture.pki.TestFederation
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val DOMAIN: String = "prod.example"
private const val DOMAIN_LINE: String = "trustDomain: $DOMAIN"
private const val OPERATOR: String = "spiffe://prod.example/service/operator"

private const val MOST: Int = 10
private const val MOST_ZONES: Int = 64
private const val PLACE_REFUSALS: Int = 3
private const val CELL_NAME: String = "euw1-a"
private const val REGION_NAME: String = "euw1"
private const val ZONE_A: String = "zone-a"
private const val ROOT: String = "federation-root"

class ControlPlaneSectionTest : FunSpec({
    context("the section control-plane") {
        test("configures the control plane with the trust domain, the durations and the operators of the text") {
            val text = yamlOf(
                DOMAIN_LINE,
                "instanceTtl: 15s",
                "leadership: 5s",
                "admins: [$OPERATOR]",
                "maxInstances: $MOST",
                "maxWatches: $MOST",
            )
            val model = ControlPlaneSection.definition.valueOf(text)
            val prepared = ControlPlaneSection.prepare(model, MemoryMaterials().materials())
            val configured = prepared.shouldBeInstanceOf<Outcome.Success<Configured<ControlPlaneBuilder>>>().value
            val builder = ControlPlaneBuilder()
            configured.applyTo(builder)
            val configuration = builder.build()
            configuration.trustDomain?.name shouldBe DOMAIN
            configuration.instanceTtl shouldBe 15.seconds
            configuration.leadership shouldBe 5.seconds
            listOf(configuration.maxInstances, configuration.maxWatches) shouldBe listOf(MOST, MOST)
            configuration.admins shouldBe setOf(OPERATOR)
        }

        test("federates the cell under the offline roots its materials name and refuses too many of them") {
            val federation = TestFederation.create()
            val materials = MemoryMaterials()
            materials.certificate(name = ROOT, certificate = federation.certificate)
            val model = ControlPlaneSection.definition.valueOf(yamlOf(DOMAIN_LINE, "federationRoots: [$ROOT]"))
            val prepared = ControlPlaneSection.prepare(model, materials.materials())
            val configured = prepared.shouldBeInstanceOf<Outcome.Success<Configured<ControlPlaneBuilder>>>().value
            val builder = ControlPlaneBuilder()
            configured.applyTo(builder)
            val configuration = builder.build()
            configuration.federationRoots shouldBe listOf(federation.certificate)
            val missing = ControlPlaneSection.prepare(model, MemoryMaterials().materials())
            missing.shouldBeInstanceOf<Outcome.Failure<*>>()
            val crowded = List(ControlPlaneBuilder.MAX_FEDERATION_ROOTS + 1) { index -> "root-$index" }
            val refused = ControlPlaneSection.definition.resolutionOf(
                yamlOf(DOMAIN_LINE, "federationRoots: [${crowded.joinToString()}]"),
            )
            refused.shouldBeInstanceOf<Resolution.Rejected>()
        }

        test("places the control plane in its cell, its region and its zones") {
            val text = yamlOf(DOMAIN_LINE, "cell: $CELL_NAME", "region: euw1", "zones: [zone-a, zone-b]")
            val model = ControlPlaneSection.definition.valueOf(text)
            val prepared = ControlPlaneSection.prepare(model, MemoryMaterials().materials())
            val configured = prepared.shouldBeInstanceOf<Outcome.Success<Configured<ControlPlaneBuilder>>>().value
            val builder = ControlPlaneBuilder()
            configured.applyTo(builder)
            val configuration = builder.build()
            configuration.cell shouldBe CELL_NAME
            configuration.region shouldBe REGION_NAME
            configuration.zones shouldBe setOf(ZONE_A, "zone-b")
            val misplaced = yamlOf(DOMAIN_LINE, "cell: Bad Cell", "region: _", "zones: [Bad Zone]")
            val rejected = ControlPlaneSection.definition.resolutionOf(misplaced)
            val refusals = rejected.shouldBeInstanceOf<Resolution.Rejected>().diagnostics
            refusals.count { diagnostic -> diagnostic.isError } shouldBe PLACE_REFUSALS
        }

        test("refuses more zones than a cell may have") {
            val zones = (0..MOST_ZONES).joinToString { index -> "zone-$index" }
            val crowded = ControlPlaneSection.definition.resolutionOf(yamlOf(DOMAIN_LINE, "zones: [$zones]"))
            val refusals = crowded.shouldBeInstanceOf<Resolution.Rejected>().diagnostics
            refusals.count { diagnostic -> diagnostic.isError } shouldBe 1
        }

        test("refuses a bad trust domain, bad operators and durations out of their range") {
            val text = yamlOf("trustDomain: Bad Domain", "instanceTtl: 1s", "leadership: 2m", "admins: [operator]")
            val rejected = ControlPlaneSection.definition.resolutionOf(text).shouldBeInstanceOf<Resolution.Rejected>()
            val errors = rejected.diagnostics.filter { diagnostic -> diagnostic.isError }
            errors.map { diagnostic -> diagnostic.code } shouldBe listOf(
                ViolationCodes.INVALID,
                ViolationCodes.INVALID,
                ViolationCodes.OUT_OF_RANGE,
                ViolationCodes.OUT_OF_RANGE,
            )
            val slow = ControlPlaneSection.definition.resolutionOf(yamlOf(DOMAIN_LINE, "instanceTtl: 10m"))
            slow.shouldBeInstanceOf<Resolution.Rejected>()
            val quick = ControlPlaneSection.definition.resolutionOf(yamlOf(DOMAIN_LINE, "leadership: 1s"))
            quick.shouldBeInstanceOf<Resolution.Rejected>()
            val empty = yamlOf(DOMAIN_LINE, "maxInstances: 0", "maxWatches: 0")
            ControlPlaneSection.definition.resolutionOf(empty).shouldBeInstanceOf<Resolution.Rejected>()
            val crowded = yamlOf(
                DOMAIN_LINE,
                "maxInstances: ${ControlPlaneBuilder.MAX_INSTANCES + 1}",
                "maxWatches: ${ControlPlaneBuilder.MAX_WATCHES + 1}",
            )
            val refused = ControlPlaneSection.definition.resolutionOf(crowded).shouldBeInstanceOf<Resolution.Rejected>()
            refused.diagnostics.count { diagnostic -> diagnostic.isError } shouldBe 2
        }
    }

    context("the model of the section") {
        test("reads, writes and shows every field") {
            val model = ControlPlaneModel(
                trustDomain = DOMAIN,
                instanceTtl = 1.minutes,
                leadership = 5.seconds,
                adminIds = listOf(OPERATOR),
                cell = CELL_NAME,
                region = REGION_NAME,
                zoneNames = listOf(ZONE_A),
                federationRoots = listOf(ROOT),
                maxInstances = MOST,
                maxWatches = MOST,
            )
            checkRoundTrips(ControlPlaneModel.serializer(), empty = ControlPlaneModel(), full = model)
            model.admins shouldBe listOf(OPERATOR)
            model shouldNotBe DOMAIN
            model.hashCode() shouldBe model.hashCode()
            model.toString() shouldContain "admins=1"
            model.zones shouldBe listOf(ZONE_A)
        }
    }
})
