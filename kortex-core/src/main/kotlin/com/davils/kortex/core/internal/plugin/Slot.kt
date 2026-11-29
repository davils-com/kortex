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

package com.davils.kortex.core.internal.plugin

import com.davils.kortex.core.plugin.Dependency
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi

@OptIn(ExperimentalAtomicApi::class)
internal class Slot<D>(private val plugin: String) : Dependency<D> {
    private val filled: AtomicReference<Filled<D>?> = AtomicReference(null)

    fun fill(instance: D) {
        filled.store(Filled(instance))
    }

    override fun get(): D {
        val current = checkNotNull(filled.load()) { "$plugin is reachable only once the plugin that needs it starts" }
        return current.instance
    }

    override fun toString(): String = "Dependency($plugin)"

    private class Filled<D>(val instance: D)
}
