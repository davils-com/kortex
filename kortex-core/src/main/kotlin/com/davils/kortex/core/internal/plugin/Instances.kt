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

package com.davils.kortex.core.internal.plugin

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableMap
import com.davils.kortex.core.plugin.Plugin
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi

@OptIn(ExperimentalAtomicApi::class)
internal class Instances {
    private val started: AtomicReference<Map<Plugin<*, *, *>, Any>> = AtomicReference(emptyMap())

    fun <I : Any> put(plugin: Plugin<*, *, I>, instance: I) {
        val current = started.load()
        started.store((current + (plugin to instance)).immutableMap())
    }

    fun clear() {
        started.store(emptyMap())
    }

    fun <I : Any> require(plugin: Plugin<*, *, I>): I {
        val current = started.load()
        @Suppress("UNCHECKED_CAST")
        return current.getValue(plugin) as I
    }

    fun <I : Any> find(plugin: Plugin<*, *, I>): I? {
        val current = started.load()
        @Suppress("UNCHECKED_CAST")
        return current[plugin] as I?
    }
}
