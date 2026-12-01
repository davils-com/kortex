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

package com.davils.kortex.core.coordination

import com.davils.kore.core.annotation.DavilsInternal
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import kotlin.time.ComparableTimeMark
import kotlin.time.Duration
import kotlin.time.TimeSource

private const val BEATS: Int = 3
private const val TRUSTED_BEATS: Int = 2

/**
 * Campaigns for a lease by attempting to take or renew it every third of [ttl]: the leadership is
 * [Leadership.Leading] while the last attempt that answered held the lease and was made within two thirds of [ttl],
 * and [Leadership.Following] otherwise. A lease the holder holds when the collection ends is released through
 * [release].
 *
 * @param ttl the time to live of the lease.
 * @param timeSource the source of the time that measures how long a tenure is proven.
 * @param acquire one attempt to take or renew the lease.
 * @param release releases the tenure of a fence; it must not throw for an expected failure.
 * @return the leadership as it changes, starting with [Leadership.Following].
 * @since 1.0.0
 */
@DavilsInternal
public fun campaigned(
    ttl: Duration,
    timeSource: TimeSource.WithComparableMarks,
    acquire: suspend () -> Acquisition,
    release: suspend (Fence) -> Unit,
): Flow<Leadership> {
    val beat = ttl / BEATS
    val trusted = beat * TRUSTED_BEATS
    val leaderships = flow {
        emit(Leadership.Following)
        var held: Fence? = null
        var proven: ComparableTimeMark = timeSource.markNow()
        try {
            while (true) {
                val attempt = acquire()
                val isStale = proven.elapsedNow() >= trusted
                if (attempt is Acquisition.Held) proven = timeSource.markNow()
                held = heldAfter(attempt = attempt, held = held, isStale = isStale)
                emit(held?.let(Leadership::Leading) ?: Leadership.Following)
                delay(beat)
            }
        } finally {
            held?.let { fence -> withContext(NonCancellable) { release(fence) } }
        }
    }
    return leaderships.distinctUntilChanged()
}

private fun heldAfter(attempt: Acquisition, held: Fence?, isStale: Boolean): Fence? = when (attempt) {
    is Acquisition.Held -> attempt.fence
    Acquisition.Refused -> null
    Acquisition.Failed -> held.takeUnless { isStale }
}
