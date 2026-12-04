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
    is Seen.Bookmark, is Seen.Lost -> items
}

internal fun revisionOf(seen: Seen<*>): Long? = when (seen) {
    is Seen.Put -> seen.revision
    is Seen.Deleted -> seen.revision
    is Seen.Bookmark -> seen.revision
    is Seen.Lost -> null
}

internal class Informer<T>(
    private val source: Source<T>,
    private val pause: Duration,
    private val changed: (Map<String, T>) -> Unit,
) {
    private val synced: AtomicBoolean = AtomicBoolean(false)
    private val items: AtomicReference<Map<String, T>> = AtomicReference(emptyMap())
    private val version: AtomicReference<Long?> = AtomicReference(null)

    val isSynced: Boolean get() = synced.load()

    suspend fun run(): Nothing {
        while (true) {
            attempted { follow() }
            delay(pause)
        }
    }

    suspend fun follow() {
        val after = version.load() ?: relisted() ?: return
        val changes = source.watch(after).takeWhile { seen -> seen !is Seen.Lost }
        changes.collect { seen -> applied(seen) }
        version.store(null)
    }

    private suspend fun relisted(): Long? {
        val listed = source.list() ?: return null
        publish(listed.items)
        synced.store(true)
        version.store(listed.version)
        return listed.version
    }

    private fun applied(seen: Seen<T>) {
        publish(appliedOf(items.load(), seen))
        revisionOf(seen)?.let { revision -> version.store(revision) }
    }

    private fun publish(found: Map<String, T>) {
        items.store(found)
        changed(found)
    }
}
