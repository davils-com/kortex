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

package com.davils.kortex.core.coordination.internal

import com.davils.kortex.core.coordination.Fence
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlin.time.Clock
import kotlin.time.ComparableTimeMark
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

internal class Proof(
    val fence: Fence,
    private val begun: ComparableTimeMark,
    private val begunAt: Instant,
    private val trusted: Duration,
    private val clock: Clock,
) {
    val remaining: Duration
        get() {
            val elapsed = maxOf(a = begun.elapsedNow(), b = clock.now() - begunAt)
            return (trusted - elapsed).coerceAtLeast(Duration.ZERO)
        }

    val isExpired: Boolean get() = !remaining.isPositive()

    suspend fun <T : Any> during(block: suspend () -> T): T? = coroutineScope {
        val running = async { block() }
        val expiring = launch { expire() }
        val finished = select<T?> {
            running.onAwait { result -> result }
            expiring.onJoin { null }
        }
        currentCoroutineContext().job.cancelChildren()
        finished
    }

    private suspend fun expire() {
        while (!isExpired) delay(remaining.coerceIn(minimumValue = LEAST_STEP, maximumValue = MOST_STEP))
    }

    private companion object {
        private val LEAST_STEP: Duration = 1.milliseconds
        private val MOST_STEP: Duration = 1.seconds
    }
}
