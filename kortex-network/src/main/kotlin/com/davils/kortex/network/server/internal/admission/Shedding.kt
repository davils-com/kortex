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

package com.davils.kortex.network.server.internal.admission

import com.davils.kore.core.concurrency.Criticality
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.fetchAndUpdate
import kotlin.time.ComparableTimeMark
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

internal class Shedding(
    private val timeSource: TimeSource.WithComparableMarks,
    private val quiet: Duration = QUIET,
    private val sustained: Duration = SUSTAINED,
) {
    private val episode: AtomicReference<Episode?> = AtomicReference(null)

    val isShedding: Boolean get() = episode.load() != null

    val isDegraded: Boolean
        get() {
            val run = episode.load()?.critical ?: return false
            return run.since.elapsedNow() >= sustained && isRecent(run.last)
        }

    fun rejected(criticality: Criticality): Boolean {
        val isCritical = criticality >= Criticality.Critical
        val now = timeSource.markNow()
        val previous = episode.fetchAndUpdate { current ->
            after(
                current = current,
                now = now,
                isCritical = isCritical,
            )
        }
        return previous == null
    }

    fun admitted(): Boolean {
        val current = episode.load() ?: return false
        val isOver = !isRecent(current.lastRejected)
        return isOver && episode.compareAndSet(expectedValue = current, newValue = null)
    }

    private fun after(current: Episode?, now: ComparableTimeMark, isCritical: Boolean): Episode {
        val ongoing = current?.critical?.takeIf { run -> isRecent(run.last) }
        val started = Run(since = ongoing?.since ?: now, last = now)
        return Episode(lastRejected = now, critical = started.takeIf { isCritical } ?: ongoing)
    }

    private fun isRecent(mark: ComparableTimeMark): Boolean = mark.elapsedNow() < quiet

    private class Episode(val lastRejected: ComparableTimeMark, val critical: Run?)

    private class Run(val since: ComparableTimeMark, val last: ComparableTimeMark)

    companion object {
        val QUIET: Duration = 10.seconds

        val SUSTAINED: Duration = 30.seconds
    }
}
