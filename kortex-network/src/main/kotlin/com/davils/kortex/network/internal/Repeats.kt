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

package com.davils.kortex.network.internal

import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.time.ComparableTimeMark
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

@OptIn(ExperimentalAtomicApi::class)
internal class Repeats {
    private val clock: AtomicReference<TimeSource.WithComparableMarks> = AtomicReference(TimeSource.Monotonic)
    private val lines: MutableMap<String, Line> = mutableMapOf()

    fun attach(timeSource: TimeSource.WithComparableMarks) {
        clock.store(timeSource)
    }

    fun omittedOf(subject: String): Int? = synchronized(lines) {
        val key = subject.takeIf { lines.size < MAX_SUBJECTS || subject in lines }.orEmpty()
        val known = lines[key]
        val isRepeated = known != null && known.written.elapsedNow() < INTERVAL
        if (isRepeated) known.omitted += 1
        if (!isRepeated) lines[key] = Line(clock.load().markNow())
        val omitted = known?.omitted ?: 0
        omitted.takeUnless { isRepeated }
    }

    companion object {
        const val MAX_SUBJECTS: Int = 256
        val INTERVAL: Duration = 10.seconds
    }

    private class Line(val written: ComparableTimeMark) {
        var omitted: Int = 0
    }
}
