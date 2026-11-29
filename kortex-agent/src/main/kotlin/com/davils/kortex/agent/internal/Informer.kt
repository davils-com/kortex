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

@file:OptIn(ExperimentalAtomicApi::class)

package com.davils.kortex.agent.internal

import com.davils.kore.core.failure.attempted
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.takeWhile
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.time.Duration

internal fun <T> appliedOf(items: Map<String, T>, seen: Seen<T>): Map<String, T> = when (seen) {
    is Seen.Put -> items + (seen.name to seen.resource)
    is Seen.Deleted -> items - seen.name
    is Seen.Lost -> items
}

internal class Informer<T>(
    private val source: Source<T>,
    private val pause: Duration,
    private val changed: (Map<String, T>) -> Unit,
) {
    private val synced: AtomicBoolean = AtomicBoolean(false)
    private val items: AtomicReference<Map<String, T>> = AtomicReference(emptyMap())

    val isSynced: Boolean get() = synced.load()

    suspend fun run(): Nothing {
        while (true) {
            attempted { follow() }
            delay(pause)
        }
    }

    suspend fun follow() {
        val listed = source.list() ?: return
        publish(listed.items)
        synced.store(true)
        val changes = source.watch(listed.version).takeWhile { seen -> seen !is Seen.Lost }
        changes.collect { seen -> publish(appliedOf(items.load(), seen)) }
    }

    private fun publish(found: Map<String, T>) {
        items.store(found)
        changed(found)
    }
}
