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
package com.davils.kortex.core.flags

import com.davils.konfig.core.resolve.Resolution
import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.core.configuration.Configured
import com.davils.kortex.fixture.configuration.MemoryMaterials
import com.davils.kortex.fixture.configuration.checkRoundTrips
import com.davils.kortex.fixture.configuration.resolutionOf
import com.davils.kortex.fixture.configuration.valueOf
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf

private const val CELL: String = "cell-a"
private const val REGION: String = "eu-central"
private const val ZONE: String = "zone-a"
private const val MISPLACED: String = "zone: Zone_A"

private val PLACED: String = listOf("cell: $CELL", "region: $REGION", "zone: $ZONE").joinToString(separator = "\n")

class FlagsSectionTest : FunSpec({
    context("the section flags") {
        test("sets the cell, region and zone the flags are evaluated in and refuses a place that is no label") {
            val model = FlagsSection.definition.valueOf(PLACED)
            model shouldBe FlagsModel(cell = CELL, region = REGION, zone = ZONE)
            model.toString() shouldBe "FlagsModel(cell=$CELL, region=$REGION, zone=$ZONE)"
            (model == Any()) shouldBe false
            model.hashCode() shouldBe FlagsModel(cell = CELL, region = REGION, zone = ZONE).hashCode()
            val prepared = FlagsSection.prepare(model, MemoryMaterials().materials())
            val configured = prepared.shouldBeInstanceOf<Outcome.Success<Configured<FlagsBuilder>>>().value
            val builder = FlagsBuilder()
            configured.applyTo(builder)
            val settings = builder.build()
            settings.cell shouldBe CELL
            settings.region shouldBe REGION
            settings.zone shouldBe ZONE
            val refused = FlagsSection.definition.resolutionOf(MISPLACED)
            val rejected = refused.shouldBeInstanceOf<Resolution.Rejected>()
            val errors = rejected.diagnostics.filter { diagnostic -> diagnostic.isError }
            errors.map { diagnostic -> diagnostic.code } shouldBe listOf(FlagsConfiguration.INVALID_PLACE)
            val away = FlagsBuilder()
            away.region = "Not A Region"
            away.zone = "Not A Zone"
            away.validate().violations.map { found -> found.path.toString() } shouldBe listOf("region", "zone")
            checkRoundTrips(FlagsModel.serializer(), empty = FlagsModel(), full = model)
            FlagsModel().toString() shouldBe "FlagsModel(cell=, region=, zone=)"
        }
    }
})
