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

package com.davils.kortex.controlplane.internal.federation

import com.davils.kortex.controlplane.internal.federation.fixture.importedName
import com.davils.kortex.controlplane.internal.federation.fixture.peeringOf
import com.davils.kortex.controlplane.internal.federation.fixture.sliceOf
import com.davils.kortex.network.api.controlplane.model.ControlPlaneEndpointSlice
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private fun offered(index: Int, vararg instances: String): ControlPlaneEndpointSlice =
    sliceOf(name = "orders-x-00$index", instances = instances.toList())

private fun planOf(
    offered: List<ControlPlaneEndpointSlice>,
    held: List<ControlPlaneEndpointSlice> = emptyList(),
    endpoints: Int = 2,
): ImportPlan = importPlanOf(
    peering = peeringOf(),
    offered = offered,
    held = held,
    share = FederationLimits(endpoints = endpoints),
)

private fun instancesOf(plan: ImportPlan): Map<String, List<String>> = plan.written.associate { slice ->
    slice.metadata.name to slice.endpoints.map { endpoint -> endpoint.instance }
}

class ImportPlanTest : FunSpec({
    context("a held slice beyond the share of its peer") {
        val held = planOf(
            offered = listOf(offered(0, "a", "b"), offered(1, "c", "d")),
            endpoints = 4,
        ).written

        test("stays as it is while the peer offers the same") {
            val plan = planOf(offered = listOf(offered(0, "a", "b"), offered(1, "c", "d")), held = held)
            plan.written shouldBe emptyList()
            plan.dropped shouldBe emptyList()
            plan.isLimited shouldBe true
        }

        test("loses the endpoints the peer no longer offers and gains none") {
            val plan = planOf(offered = listOf(offered(0, "a", "b"), offered(1, "d", "e")), held = held)
            instancesOf(plan) shouldBe mapOf(importedName(1) to listOf("d"))
            plan.dropped shouldBe emptyList()
        }

        test("goes away once the peer offers none of its endpoints") {
            val plan = planOf(offered = listOf(offered(0, "a", "b"), offered(1, "e", "f")), held = held)
            plan.written shouldBe emptyList()
            plan.dropped.map { slice -> slice.metadata.name } shouldBe listOf(importedName(1))
        }
    }
})
