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

package com.davils.kortex.example.people

import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.core.configuration.TlsMaterial
import com.davils.kortex.example.operator.FleetPlan
import kotlinx.serialization.Serializable

@Serializable
internal class PeopleModel(
    val login: String = "",
    val payment: String = "",
    val origin: String = "",
    val tenant: String = "acme",
    val callback: String = "",
    val tls: TlsMaterial = TlsMaterial(),
) : Validatable {
    override fun ValidationScope.validate() {
        val areSecure = listOf(login, payment, origin, callback).all { address -> address.startsWith("https://") }
        if (!areSecure) fail(::login, "and the other addresses must begin with https://", FleetPlan.INVALID)
    }

    override fun toString(): String = "PeopleModel(login=$login, payment=$payment)"
}
