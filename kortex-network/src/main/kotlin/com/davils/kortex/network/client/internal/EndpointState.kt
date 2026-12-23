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

package com.davils.kortex.network.client.internal

import com.davils.kortex.network.client.Endpoint
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.incrementAndFetch
import kotlin.concurrent.atomics.minusAssign
import kotlin.concurrent.atomics.plusAssign
import kotlin.time.ComparableTimeMark
import kotlin.time.Duration
import kotlin.time.TimeSource

@OptIn(ExperimentalAtomicApi::class)
internal class EndpointState(val endpoint: Endpoint, private val timeSource: TimeSource.WithComparableMarks) {
    private val calls: AtomicInt = AtomicInt(0)
    private val failures: AtomicInt = AtomicInt(0)
    private val ejectedUntil: AtomicReference<ComparableTimeMark?> = AtomicReference(null)

    val inFlight: Int get() = calls.load()

    val isEjected: Boolean get() = ejectedUntil.load()?.hasNotPassedNow() == true

    fun enter() {
        calls += 1
    }

    fun leave() {
        calls -= 1
    }

    fun succeeded() {
        failures.store(0)
        ejectedUntil.store(null)
    }

    fun penalized(penalty: Duration) {
        ejectedUntil.store(timeSource.markNow() + penalty)
    }

    fun failed(limit: Int, ejection: Duration) {
        if (failures.incrementAndFetch() < limit) return
        failures.store(limit - 1)
        ejectedUntil.store(timeSource.markNow() + ejection)
    }
}
