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

import com.davils.kontext.core.Module
import com.davils.kontext.core.Profile
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope

/**
 * The validated configuration of the addon [Kontext].
 *
 * Immutable and thread-safe.
 *
 * @property profile the profile of the container.
 * @since 1.0.0
 */
public class KontextConfiguration internal constructor(
    modules: List<Module>,
    bindings: List<Binding<*>>,
    public val profile: Profile,
) : Validatable {
    /**
     * The modules of the container.
     *
     * @since 1.0.0
     */
    public val modules: List<Module> = modules.immutableList()

    internal val bindings: List<Binding<*>> = bindings.immutableList()

    override fun ValidationScope.validate() {
        val ids = bindings.map { binding -> binding.id }
        val isDistinct = ids.distinct().size == ids.size
        if (!isDistinct) fail(::bindings, "must bind every addon once", ViolationCodes.DUPLICATE_BINDING)
    }

    override fun toString(): String =
        "KontextConfiguration(profile=${profile.value}, modules=${modules.size}, bindings=$bindings)"
}
