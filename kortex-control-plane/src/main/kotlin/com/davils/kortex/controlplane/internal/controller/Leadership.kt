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

package com.davils.kortex.controlplane.internal.controller

import com.davils.kollect.core.health.Health
import com.davils.kollect.core.health.ReasonCode
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.time.ComparableTimeMark
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

internal class Leadership(
    private val patience: Duration = PATIENCE,
    private val timeSource: TimeSource.WithComparableMarks = TimeSource.Monotonic,
) {
    private val held: AtomicBoolean = AtomicBoolean(false)
    private val refusedSince: AtomicReference<ComparableTimeMark?> = AtomicReference(null)
    private val refusal: AtomicReference<String?> = AtomicReference(null)
    private val marks: ConcurrentHashMap<String, ComparableTimeMark> = ConcurrentHashMap()

    val isLeading: Boolean get() = held.load()

    fun taken(tasks: Collection<String> = emptyList()) {
        marks.clear()
        tasks.forEach(::worked)
        held.store(true)
    }

    fun lost() {
        held.store(false)
        marks.clear()
    }

    fun worked(task: String) {
        marks[task] = timeSource.markNow()
    }

    fun admitted() {
        refusedSince.store(null)
        refusal.store(null)
    }

    fun refused(code: String): Boolean {
        val _ = refusedSince.compareAndSet(expectedValue = null, newValue = timeSource.markNow())
        return refusal.exchange(code) != code
    }

    fun health(): Health {
        val working = marks.values.takeIf { isLeading }.orEmpty()
        val waited = working + listOfNotNull(refusedSince.load())
        val isStuck = waited.any { mark -> mark.elapsedNow() > patience }
        return Health.degraded(ReasonCode.Reported).takeIf { isStuck } ?: Health.Up
    }

    private companion object {
        private val PATIENCE: Duration = 30.seconds
    }
}
