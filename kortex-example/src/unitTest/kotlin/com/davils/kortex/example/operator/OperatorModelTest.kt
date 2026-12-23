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

package com.davils.kortex.example.operator

import com.davils.kore.core.validation.validate
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private val members: List<String> = listOf("etcd-1")

private fun modelOf(fleet: FleetPlan, named: List<String> = members, material: String = "material"): OperatorModel =
    OperatorModel(material = material, data = "data", members = named, fleets = mapOf("ai" to fleet))

private fun OperatorModel.isValid(): Boolean = validate("operator").errors.isEmpty()

class OperatorModelTest : FunSpec({
    context("the plan of the operator") {
        test("takes a fleet with enough instances") {
            val fleet = FleetPlan(replicas = 2, minReady = 1, instances = listOf("ai-1", "ai-2"))
            modelOf(fleet).isValid() shouldBe true
        }

        test("refuses a fleet that can never be met") {
            modelOf(FleetPlan(replicas = 2, minReady = 1, instances = listOf("ai-1"))).isValid() shouldBe false
            modelOf(FleetPlan(replicas = 1, minReady = 2, instances = listOf("ai-1"))).isValid() shouldBe false
            modelOf(FleetPlan(replicas = 1, minReady = -1, instances = listOf("ai-1"))).isValid() shouldBe false
        }

        test("refuses names that would leave the directory of the material") {
            modelOf(FleetPlan(instances = listOf("../ai"))).isValid() shouldBe false
            modelOf(FleetPlan(), named = listOf("../etcd")).isValid() shouldBe false
            modelOf(FleetPlan(), named = emptyList()).isValid() shouldBe false
        }

        test("refuses a plan without its directories") {
            modelOf(FleetPlan(), material = " ").isValid() shouldBe false
        }
    }
})
