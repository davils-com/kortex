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

package com.davils.kortex.controlplane.internal.api

import com.davils.kortex.controlplane.fixture.FIRST
import com.davils.kortex.controlplane.fixture.instanceOf
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private const val ZONE: String = "zone-a"
private const val CELL: String = "cell"
private const val REGION: String = "region"

class PlacingTest : FunSpec({
    context("the zones of a cell") {
        test("take every zone when the cell names none, and only its own zones otherwise") {
            val open = Placing(cell = CELL, region = REGION, zones = emptySet())
            open.isKnown("anywhere") shouldBe true
            open.isKnown(null) shouldBe true
            val closed = Placing(cell = CELL, region = REGION, zones = setOf(ZONE))
            closed.isKnown(ZONE) shouldBe true
            closed.isKnown("zone-b") shouldBe false
            closed.isKnown(null) shouldBe true
        }

        test("stamp the cell, the region and the claimed zone on an instance") {
            val placing = Placing(cell = CELL, region = REGION, zones = setOf(ZONE))
            val instance = instanceOf(FIRST)
            val claimed = instance.copy(spec = instance.spec.copy(zone = ZONE))
            val locality = placing.placed(claimed).status.locality
            locality?.cell shouldBe CELL
            locality?.region shouldBe REGION
            locality?.zone shouldBe ZONE
        }
    }
})
