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
import com.davils.kore.core.random.Entropy
import com.davils.kore.core.random.SecureEntropy
import com.davils.kore.core.random.nextFraction
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.produceIn
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.time.ComparableTimeMark
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

private const val LEAST: Double = 0.5

internal fun <T> appliedOf(items: Map<String, T>, seen: Seen<T>): Map<String, T> = when (seen) {
    is Seen.Put -> items + (seen.name to seen.resource)
    is Seen.Deleted -> items - seen.name
    is Seen.Bookmark, is Seen.Ended, is Seen.Lost -> items
}

internal fun revisionOf(seen: Seen<*>): Long? = when (seen) {
    is Seen.Put -> seen.revision
    is Seen.Deleted -> seen.revision
    is Seen.Bookmark -> seen.revision
    is Seen.Ended, is Seen.Lost -> null
}

internal class Informer<T>(
    private val source: Source<T>,
    private val pause: Duration,
    private val silence: Duration = 30.seconds,
    val resource: String = "",
    private val unread: (String) -> Unit = {},
    private val timeSource: TimeSource.WithComparableMarks = TimeSource.Monotonic,
    private val entropy: Entropy = SecureEntropy,
    private val changed: (Map<String, T>) -> Unit,
) {
    private val synced: AtomicBoolean = AtomicBoolean(false)
    private val items: AtomicReference<Map<String, T>> = AtomicReference(emptyMap())
    private val version: AtomicReference<Long?> = AtomicReference(null)
    private val refused: AtomicReference<String?> = AtomicReference(null)
    private val refusal: AtomicReference<Duration> = AtomicReference(Duration.ZERO)
    private val confirmed: AtomicReference<ComparableTimeMark?> = AtomicReference(null)

    val isSynced: Boolean get() = synced.load()

    val age: Duration? get() = confirmed.load()?.elapsedNow()

    suspend fun run(): Nothing {
        while (true) {
            attempted { follow() }
            delay(rest())
        }
    }

    fun rest(): Duration {
        val fraction = entropy.nextFraction()
        val asked = refusal.exchange(Duration.ZERO)
        return maxOf(a = pause * (LEAST + fraction), b = asked + pause * fraction)
    }

    suspend fun follow() {
        val after = version.load() ?: relisted() ?: return
        coroutineScope {
            val lasting = source.watch(after).catch { emit(Seen.Ended(Duration.ZERO)) }
            val changes = lasting.produceIn(this)
            var next = heard(changes)
            while (next != null && isOngoing(next)) {
                applied(next)
                next = heard(changes)
            }
            changes.cancel()
        }
    }

    private fun isOngoing(seen: Seen<T>): Boolean {
        if (seen is Seen.Ended) refusal.store(seen.retryAfter)
        if (seen is Seen.Lost) version.store(null)
        return seen !is Seen.Ended && seen !is Seen.Lost
    }

    private suspend fun heard(changes: ReceiveChannel<Seen<T>>): Seen<T>? =
        withTimeoutOrNull(silence) { changes.receiveCatching() }?.getOrNull()

    private suspend fun relisted(): Long? {
        val read = attempted { source.list() }
        val listed = read.getOrNull()
        val failure = (listed as? Unread)?.reason ?: read.exceptionOrNull()?.let { cause -> cause::class.simpleName }
        if (failure != refused.exchange(failure)) failure?.let(unread)
        return (listed as? Listing<T>)?.let(::taken)
    }

    private fun taken(listed: Listing<T>): Long {
        publish(listed.items)
        synced.store(true)
        version.store(listed.version)
        confirmed.store(timeSource.markNow())
        return listed.version
    }

    private fun applied(seen: Seen<T>) {
        publish(appliedOf(items.load(), seen))
        revisionOf(seen)?.let { revision -> version.store(revision) }
        confirmed.store(timeSource.markNow())
    }

    private fun publish(found: Map<String, T>) {
        items.store(found)
        changed(found)
    }
}
