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

package com.davils.kortex.server.internal.admission

import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.AtomicLong
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.incrementAndFetch
import kotlin.concurrent.atomics.update
import kotlin.math.roundToLong
import kotlin.time.Duration
import kotlin.time.Duration.Companion.nanoseconds

internal class Estimates(private val minimumSamples: Int = MINIMUM_SAMPLES) {
    private val operations: ConcurrentHashMap<String, Estimate> = ConcurrentHashMap()

    val size: Int get() = operations.size

    fun record(operation: String, handlerTime: Duration) {
        val isMeasured = handlerTime.isPositive() && handlerTime.isFinite()
        if (!isMeasured) return
        val estimate = operations[operation] ?: track(operation) ?: return
        estimate.add(handlerTime.inWholeNanoseconds)
    }

    fun of(operation: String): Duration? {
        val estimate = operations[operation] ?: return null
        return estimate.average().takeIf { estimate.samples >= minimumSamples }
    }

    private fun track(operation: String): Estimate? {
        if (operations.size >= MAX_OPERATIONS) return null
        return operations.computeIfAbsent(operation) { Estimate() }
    }

    private inner class Estimate {
        private val nanos: AtomicLong = AtomicLong(0L)
        private val counted: AtomicInt = AtomicInt(0)

        val samples: Int get() = counted.load()

        fun average(): Duration = nanos.load().nanoseconds

        fun add(sample: Long) {
            val count = counted.load()
            if (count < minimumSamples) counted.incrementAndFetch()
            nanos.update { current -> smoothed(current = current, sample = sample, isFirst = count == 0) }
        }

        private fun smoothed(current: Long, sample: Long, isFirst: Boolean): Long {
            if (isFirst) return sample
            return (current + (sample - current) * WEIGHT).roundToLong()
        }
    }

    companion object {
        const val MAX_OPERATIONS: Int = 4_096

        const val MINIMUM_SAMPLES: Int = 100

        private const val WEIGHT: Double = 0.1
    }
}
