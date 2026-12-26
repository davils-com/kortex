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
import com.davils.kortex.controlplane.internal.controller.Slicing
import com.davils.kortex.network.api.controlplane.model.ControlPlaneConditions
import com.davils.kortex.network.api.controlplane.model.ControlPlaneEndpointSlice
import com.davils.kortex.network.api.controlplane.model.ControlPlaneInstanceStatus
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMetadata
import com.davils.kortex.network.api.controlplane.model.ControlPlaneOrigin
import com.davils.kortex.network.api.controlplane.model.ControlPlaneSliceEndpoint
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private const val ZONE: String = "zone-a"
private const val CELL: String = "cell"
private const val REGION: String = "region"

private const val RENAMED: String = "eu-1"

private val readyStatus: ControlPlaneInstanceStatus = ControlPlaneInstanceStatus(ready = true)

private fun sliceIn(cell: String, region: String): Pair<String, ControlPlaneEndpointSlice> {
    val service = instanceOf(FIRST).spec.service
    val name = Slicing.nameOf(cell = cell, service = service, index = 0)
    val conditions = ControlPlaneConditions(serving = true, stale = false)
    return name to ControlPlaneEndpointSlice(
        metadata = ControlPlaneMetadata(name = name),
        service = service,
        origin = ControlPlaneOrigin(cell = cell, region = region),
        endpoints = listOf(ControlPlaneSliceEndpoint(instance = FIRST, conditions = conditions)),
    )
}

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

    context("the place of an instance while its control plane gets another cell") {
        test("is the one its slices name, and the new one once the leader wrote slices of the new cell") {
            val placing = Placing(cell = RENAMED, region = RENAMED, zones = emptySet())
            val instance = Placing(cell = CELL, region = REGION, zones = emptySet()).placed(instanceOf(FIRST))
            val former = sliceIn(cell = CELL, region = REGION)
            placing.seenIn(slices = emptyMap(), instance = instance)?.cell shouldBe CELL
            val before = placing.seenIn(slices = mapOf(former), instance = instance.copy(status = readyStatus))
            before?.region shouldBe REGION
            val after = placing.seenIn(
                slices = mapOf(former, sliceIn(cell = RENAMED, region = RENAMED)),
                instance = instance,
            )
            val another = instanceOf("another", service = "payments")
            placing.seenIn(slices = mapOf(former), instance = another) shouldBe null
            val unlisted = instanceOf("unlisted")
            placing.seenIn(slices = mapOf(former), instance = unlisted) shouldBe null
            after?.cell shouldBe RENAMED
            after?.region shouldBe RENAMED
        }
    }
})
