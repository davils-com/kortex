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
import com.davils.kore.core.validation.violation.ViolationCode
import kotlinx.serialization.Serializable

@Serializable
internal class FleetPlan(
    val replicas: Int = 0,
    val minReady: Int = 0,
    val instances: List<String> = emptyList(),
    val callers: List<String> = emptyList(),
) : Validatable {
    override fun ValidationScope.validate() {
        val isSized = minReady in 0..replicas && replicas <= instances.size
        if (!isSized) fail(::replicas, "must lie between minReady and the number of instances", OUT_OF_RANGE)
        val isNamed = instances.all(names::matches)
        if (!isNamed) fail(::instances, "must be labels of the domain name system", INVALID)
    }

    override fun toString(): String =
        "FleetPlan(replicas=$replicas, minReady=$minReady, instances=${instances.size}, callers=${callers.size})"

    companion object {
        val OUT_OF_RANGE: ViolationCode = ViolationCode("kortex.example.out-of-range")
        val INVALID: ViolationCode = ViolationCode("kortex.example.invalid")
        val names: Regex = Regex("[a-z0-9]([-a-z0-9]{0,61}[a-z0-9])?")
    }
}
