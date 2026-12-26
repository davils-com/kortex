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

package com.davils.kortex.controlplane.internal.api

import com.davils.kore.core.failure.attempted
import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.controlplane.ControlPlaneFailure
import com.davils.kortex.controlplane.internal.registry.Listed
import com.davils.kortex.controlplane.internal.registry.RegistryLimits
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.update
import kotlin.io.encoding.Base64
import kotlin.time.ComparableTimeMark
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

private const val SEPARATOR: Char = ':'

internal class Pages<T>(
    private val nameOf: (T) -> String,
    private val sizeOf: (T) -> Int = { _ -> 0 },
    private val timeSource: TimeSource.WithComparableMarks,
    private val maxHeld: Int = MAX_HELD,
    private val retention: Duration = RETENTION,
    private val maxBytes: Int = RegistryLimits.MAX_PAGE_BYTES,
) {
    private val held: AtomicReference<List<Held<T>>> = AtomicReference(emptyList())

    fun first(listed: Listed<T>, limit: Int?, scope: String? = null): Listed<T> {
        val sorted = listed.items.sortedBy(nameOf)
        val isWhole = limit == null || fittingOf(sorted, limit).size == sorted.size
        if (isWhole) return Listed(items = sorted, revision = listed.revision)
        val kept = Held(revision = listed.revision, items = sorted, since = timeSource.markNow(), scope = scope)
        held.update { current ->
            val others = fresh(current).filterNot { found -> found.isOf(kept.revision, scope) }
            (others + kept).takeLast(maxHeld)
        }
        return pageOf(kept = kept, after = null, limit = limit)
    }

    suspend fun next(token: String, limit: Int?, scope: String? = null): Outcome<Listed<T>, ControlPlaneFailure> {
        val place = attempted { placeOf(token) }.getOrNull()
        val kept = place?.let { (revision, _) -> heldOf(revision, scope) }
        val page = kept?.let { found -> pageOf(kept = found, after = place.second, limit = limit) }
        return page?.let { found -> Outcome.Success(found) } ?: Outcome.Failure(ControlPlaneFailure.Expired)
    }

    private fun heldOf(revision: Long, scope: String?): Held<T>? {
        val current = fresh(held.load())
        return current.lastOrNull { found -> found.isOf(revision, scope) }
    }

    private fun pageOf(kept: Held<T>, after: String?, limit: Int?): Listed<T> {
        val rest = kept.items.filter { item -> after == null || nameOf(item) > after }
        val page = limit?.let { most -> fittingOf(rest, most) } ?: rest
        val isLast = page.size == rest.size
        val next = page.lastOrNull()?.let { last -> tokenOf(kept.revision, nameOf(last)) }
        return Listed(items = page, revision = kept.revision, next = next.takeUnless { isLast })
    }

    private fun fittingOf(items: List<T>, limit: Int): List<T> {
        var bytes = 0L
        val fitting = items.take(limit).takeWhile { item ->
            bytes += sizeOf(item)
            bytes <= maxBytes
        }
        return fitting.ifEmpty { items.take(1) }
    }

    private fun fresh(current: List<Held<T>>): List<Held<T>> =
        current.filter { found -> found.since.elapsedNow() < retention }

    private fun tokenOf(revision: Long, after: String): String =
        Base64.UrlSafe.encode("$revision$SEPARATOR$after".encodeToByteArray())

    private fun placeOf(token: String): Pair<Long, String>? {
        val text = Base64.UrlSafe.decode(token).decodeToString()
        val revision = text.substringBefore(SEPARATOR).toLongOrNull()
        return revision?.let { found -> found to text.substringAfter(SEPARATOR) }
    }

    private class Held<T>(
        val revision: Long,
        val items: List<T>,
        val since: ComparableTimeMark,
        private val scope: String?,
    ) {
        fun isOf(revision: Long, scope: String?): Boolean = this.revision == revision && this.scope == scope
    }

    companion object {
        const val MAX_HELD: Int = 64

        val RETENTION: Duration = 60.seconds
    }
}
