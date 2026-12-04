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

@file:OptIn(DavilsInternal::class)

package com.davils.kortex.core.kontext

import com.davils.kollect.core.health.Impact
import com.davils.kontext.core.Module
import com.davils.kontext.core.Profile
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope

private const val NAME_MESSAGE: String = "must be a lower-case letter, then lower-case letters, digits and _"

private val indicatorNames: Regex = Regex("[a-z][a-z0-9_]{0,62}")

/**
 * The validated configuration of [Kontext], created by [KontextBuilder].
 *
 * @property profile the profile of the container.
 * @property indicator the name of the health indicator of the container.
 * @property impact how far the container pulls the readiness of the service down.
 * @since 1.0.0
 */
public class KontextConfiguration internal constructor(
    modules: List<Module>,
    bindings: List<Binding<*>>,
    public val profile: Profile,
    public val indicator: String,
    public val impact: Impact,
) : Validatable {
    /**
     * The modules of the container.
     *
     * @since 1.0.0
     */
    public val modules: List<Module> = modules.immutableList()

    internal val bindings: List<Binding<*>> = bindings.immutableList()

    override fun ValidationScope.validate() {
        if (!indicatorNames.matches(indicator)) {
            fail(::indicator, NAME_MESSAGE, ViolationCodes.INVALID_INDICATOR)
        }
        val plugins = bindings.map { binding -> binding.plugin }
        val isDistinct = plugins.distinct().size == plugins.size
        if (!isDistinct) fail(::bindings, "must bind every plugin once", ViolationCodes.DUPLICATE_BINDING)
    }

    /**
     * Shows the profile, the modules and the bound plugins.
     *
     * @return the configuration as text.
     * @since 1.0.0
     */
    override fun toString(): String =
        "KontextConfiguration(profile=${profile.value}, modules=${modules.size}, bindings=$bindings)"
}
