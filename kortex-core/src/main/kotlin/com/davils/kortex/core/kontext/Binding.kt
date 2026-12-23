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

package com.davils.kortex.core.kontext

import com.davils.kaddon.core.addon.AddonId
import com.davils.kaddon.core.addon.AddonSetup
import com.davils.kaddon.core.addon.Dependency
import com.davils.kontext.core.Container
import com.davils.kore.core.failure.attempted

@PublishedApi
internal class Binding<I : Any>(
    val id: AddonId,
    private val dependency: AddonSetup<*, *>.() -> Dependency<I>,
    private val declaration: suspend Container.(I) -> Unit,
) {
    fun requiredBy(setup: AddonSetup<*, *>): Bound<I> = Bound(
        id = id,
        dependency = setup.dependency(),
        declaration = declaration,
    )

    override fun toString(): String = "Binding($id)"

    class Bound<I : Any>(
        private val id: AddonId,
        private val dependency: Dependency<I>,
        private val declaration: suspend Container.(I) -> Unit,
    ) {
        suspend fun declareIn(container: Container, onFailure: (addon: AddonId, cause: Throwable) -> Unit) {
            val declared = attempted { container.declaration(dependency.get()) }
            declared.onFailure { cause -> onFailure(id, cause) }
            declared.getOrThrow()
        }
    }
}
