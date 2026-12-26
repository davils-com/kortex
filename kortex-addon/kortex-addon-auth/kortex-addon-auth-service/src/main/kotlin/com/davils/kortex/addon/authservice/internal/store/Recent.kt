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

package com.davils.kortex.addon.authservice.internal.store

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Instant

private const val MOST: Int = 10_000

internal class Recent<K : Any, V : Any>(
    private val clock: Clock,
    private val lifetime: Duration,
    private val most: Int = MOST,
) {
    private val known: MutableStateFlow<Map<K, Entry<V>>> = MutableStateFlow(emptyMap())

    operator fun get(key: K): V? = known.value[key]?.takeIf { entry -> entry.until > clock.now() }?.value

    fun remember(key: K, value: V) {
        val at = clock.now()
        known.update { entries ->
            keptOf(entries, at) + (key to Entry(value, at + lifetime))
        }
    }

    private fun keptOf(entries: Map<K, Entry<V>>, at: Instant): Map<K, Entry<V>> {
        if (entries.size < most) return entries
        val alive = entries.filterValues { entry -> entry.until > at }
        return alive.takeIf { alive.size < most }.orEmpty()
    }

    fun forget(key: K) {
        known.update { entries -> entries - key }
    }

    private class Entry<V : Any>(val value: V, val until: Instant)
}
