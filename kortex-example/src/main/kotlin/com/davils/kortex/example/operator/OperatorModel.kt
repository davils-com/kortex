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

import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import kotlinx.serialization.Serializable

@Serializable
internal class OperatorModel(
    val material: String = "",
    val data: String = "",
    val members: List<String> = emptyList(),
    val fleets: Map<String, FleetPlan> = emptyMap(),
) : Validatable {
    override fun ValidationScope.validate() {
        val isPlaced = material.isNotBlank() && data.isNotBlank()
        if (!isPlaced) fail(::material, "must name the directories of the material and the data", FleetPlan.INVALID)
        val isNamed = members.isNotEmpty() && members.all(FleetPlan.names::matches)
        if (!isNamed) fail(::members, "must name the members of etcd", FleetPlan.INVALID)
        each(::fleets, fleets) { fleet -> with(fleet) { validate() } }
    }

    override fun toString(): String = "OperatorModel(members=${members.size}, fleets=${fleets.keys})"
}
