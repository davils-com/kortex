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

package com.davils.kortex.core.coordination.internal

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.core.coordination.Acquisition
import com.davils.kortex.core.coordination.Fence
import com.davils.kortex.core.coordination.Leadership
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

internal class Campaign(
    ttl: Duration,
    private val timeSource: TimeSource.WithComparableMarks,
    private val clock: Clock,
    private val acquire: suspend () -> Acquisition,
    private val release: suspend (Fence) -> Unit,
) {
    private val beat: Duration = ttl / BEATS
    private val trusted: Duration = beat * TRUSTED_BEATS
    private var proof: Proof? = null
    private var isUrgent: Boolean = false

    suspend fun attempt(): Leadership {
        val held = proof
        val begun = timeSource.markNow()
        val begunAt = clock.now()
        val answered = held?.during(acquire) ?: firstUnless(held)
        isUrgent = held != null && answered == null
        proof = when (val attempt = answered ?: Acquisition.Failed) {
            is Acquisition.Held -> {
                Proof(fence = attempt.fence, begun = begun, begunAt = begunAt, trusted = trusted, clock = clock)
            }

            Acquisition.Refused -> {
                null
            }

            Acquisition.Rejected -> {
                throw IllegalArgumentException("The coordination never grants this lease to this holder")
            }

            Acquisition.Failed -> {
                held
            }
        }
        return standing()
    }

    suspend fun pause() {
        if (isUrgent) return
        val held = proof ?: return delay(beat)
        val _ = held.during { delay(beat) }
    }

    fun standing(): Leadership {
        proof = proof?.takeUnless(Proof::isExpired)
        return proof?.run { Leadership.Leading(fence) } ?: Leadership.Following
    }

    suspend fun end() {
        val held = proof ?: return
        val _ = withTimeoutOrNull(minOf(a = beat, b = LONGEST_RELEASE)) { release(held.fence) }
    }

    private suspend fun firstUnless(held: Proof?): Acquisition? {
        if (held != null) return null
        return withTimeoutOrNull(trusted) { acquire() }
    }

    private companion object {
        private const val BEATS: Int = 3
        private const val TRUSTED_BEATS: Int = 2
        private val LONGEST_RELEASE: Duration = 5.seconds
    }
}
