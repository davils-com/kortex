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

import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.time.ComparableTimeMark
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeSource

internal class Throttled<T : Any>(
    private val timeSource: TimeSource.WithComparableMarks,
    private val report: (T) -> Unit,
) {
    private val last: AtomicReference<Pair<T, ComparableTimeMark>?> = AtomicReference(null)

    val current: T? get() = last.load()?.first

    fun noted(found: T) {
        val before = last.load()
        val isKnown = before != null && before.first == found && before.second.elapsedNow() < repetition
        if (isKnown) return
        last.store(found to timeSource.markNow())
        report(found)
    }

    fun cleared() {
        last.store(null)
    }

    private companion object {
        private val repetition = 5.minutes
    }
}
