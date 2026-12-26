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

package com.davils.kortex.addon.config.internal

import com.davils.konfig.core.ConfigDefinition
import com.davils.konfig.store.Config
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.update

internal class OpenConfigs {
    private val opened: MutableStateFlow<Map<String, Result<Config<*>>>> = MutableStateFlow(emptyMap())

    val all: List<Config<*>> get() = opened.value.values.mapNotNull { result -> result.getOrNull() }

    val isDegraded: Boolean
        get() = opened.value.values.any(::isBroken)

    fun put(id: String, result: Result<Config<*>>) {
        opened.update { current -> current + (id to result) }
    }

    fun remove(id: String): Config<*>? {
        val before = opened.getAndUpdate { current -> current - id }
        return before.getValue(id).getOrNull()
    }

    fun <T> find(definition: ConfigDefinition<T>): Config<T>? {
        val config = all.firstOrNull { config -> config.definition === definition }
        return config?.let { found -> typed(found) }
    }

    suspend fun <T> await(definition: ConfigDefinition<T>): Config<T> {
        val result = opened.mapNotNull { current -> current[definition.id] }.first()
        val config = result.getOrThrow()
        check(config.definition === definition) { "The configuration ${definition.id} is open with another definition" }
        return typed(config)
    }

    private fun isBroken(result: Result<Config<*>>): Boolean =
        result.fold(onSuccess = { config -> config.isDegraded }, onFailure = { _ -> true })

    @Suppress("UNCHECKED_CAST")
    private fun <T> typed(config: Config<*>): Config<T> = config as Config<T>
}
