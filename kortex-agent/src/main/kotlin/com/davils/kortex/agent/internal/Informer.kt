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
import kotlinx.coroutines.channels.ChannelResult
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.produceIn
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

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
    private val silence: Duration = 30.seconds,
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
        val broken = AtomicBoolean(false)
        val isSilent = coroutineScope {
            val lasting = source.watch(after).takeWhile { seen -> seen !is Seen.Lost }
            val changes = lasting.catch { broken.store(true) }.produceIn(this)
            var next = heard(changes)
            while (next?.isSuccess == true) {
                applied(next.getOrThrow())
                next = heard(changes)
            }
            changes.cancel()
            next == null
        }
        if (!isSilent && !broken.load()) version.store(null)
    }

    private suspend fun heard(changes: ReceiveChannel<Seen<T>>): ChannelResult<Seen<T>>? =
        withTimeoutOrNull(silence) { changes.receiveCatching() }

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
