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

package com.davils.kortex.network.server.internal.admission

import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.AtomicLong
import kotlin.concurrent.atomics.AtomicLongArray
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.fetchAndIncrement
import kotlin.concurrent.atomics.plusAssign
import kotlin.time.ComparableTimeMark
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.nanoseconds
import kotlin.time.TimeSource

@OptIn(ExperimentalAtomicApi::class)
internal class Estimates(
    private val timeSource: TimeSource.WithComparableMarks,
    private val minimumSamples: Int = MINIMUM_SAMPLES,
) {
    private val operations: ConcurrentHashMap<String, Estimate> = ConcurrentHashMap()

    val size: Int get() = operations.size

    fun record(operation: String, handlerTime: Duration) {
        val isMeasured = handlerTime.isPositive() && handlerTime.isFinite()
        if (!isMeasured) return
        val estimate = operations[operation] ?: track(operation) ?: return
        estimate.add(handlerTime.inWholeNanoseconds)
    }

    fun of(operation: String): Duration? = operations[operation]?.median()

    fun isLate(operation: String, remaining: Duration): Boolean {
        val estimate = operations[operation] ?: return false
        val usual = estimate.median()
        return usual != null && remaining < usual && !estimate.tryProbe()
    }

    private fun track(operation: String): Estimate? {
        if (operations.size >= MAX_OPERATIONS) return null
        return operations.computeIfAbsent(operation) { Estimate() }
    }

    private inner class Estimate {
        private val recent: AtomicLongArray = AtomicLongArray(WINDOW)
        private val added: AtomicLong = AtomicLong(0L)
        private val middle: AtomicLong = AtomicLong(0L)
        private val counted: AtomicInt = AtomicInt(0)
        private val probed: AtomicReference<ComparableTimeMark> = AtomicReference(timeSource.markNow())

        fun median(): Duration? = middle.load().nanoseconds.takeIf { counted.load() >= minimumSamples }

        fun add(sample: Long) {
            val index = added.fetchAndIncrement()
            recent.storeAt((index % WINDOW).toInt(), sample)
            middle.store(medianOf((index + 1).coerceAtMost(WINDOW.toLong()).toInt()))
            if (counted.load() < minimumSamples) counted += 1
        }

        fun tryProbe(): Boolean {
            val last = probed.load()
            val isDue = last.elapsedNow() >= PROBE_INTERVAL
            return isDue && probed.compareAndSet(expectedValue = last, newValue = timeSource.markNow())
        }

        private fun medianOf(size: Int): Long {
            val samples = LongArray(size) { index -> recent.loadAt(index) }
            samples.sort()
            return samples[size / 2]
        }
    }

    companion object {
        const val MAX_OPERATIONS: Int = 4_096

        const val MINIMUM_SAMPLES: Int = 100

        const val WINDOW: Int = 31

        val PROBE_INTERVAL: Duration = 500.milliseconds
    }
}
