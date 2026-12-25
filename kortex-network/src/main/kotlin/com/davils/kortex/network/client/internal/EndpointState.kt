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
import kotlin.concurrent.atomics.update
import kotlin.time.ComparableTimeMark
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeSource

@OptIn(ExperimentalAtomicApi::class)
internal class EndpointState(endpoint: Endpoint, private val timeSource: TimeSource.WithComparableMarks) {
    private val current: AtomicReference<Endpoint> = AtomicReference(endpoint)
    private val calls: AtomicInt = AtomicInt(0)
    private val failures: AtomicInt = AtomicInt(0)
    private val ejectedUntil: AtomicReference<ComparableTimeMark?> = AtomicReference(null)
    private val pausedUntil: AtomicReference<ComparableTimeMark?> = AtomicReference(null)
    private val used: AtomicReference<ComparableTimeMark> = AtomicReference(timeSource.markNow())

    val health: ConnectionHealth = ConnectionHealth(timeSource)

    val endpoint: Endpoint get() = current.load()

    val inFlight: Int get() = calls.load()

    val isEjected: Boolean get() = isAhead(ejectedUntil) || isAhead(pausedUntil)

    val isUnused: Boolean
        get() = inFlight == 0 && !isEjected && used.load().elapsedNow() >= RETENTION

    fun offered(endpoint: Endpoint) {
        current.store(endpoint)
    }

    fun transfer(): Transfer = Transfer(timeSource)

    fun enter() {
        used.store(timeSource.markNow())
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
        val until = timeSource.markNow() + penalty
        pausedUntil.update { known -> known?.takeIf { mark -> mark > until } ?: until }
    }

    fun failed(limit: Int, ejection: Duration) {
        if (failures.incrementAndFetch() < limit) return
        failures.store(limit - 1)
        ejectedUntil.store(timeSource.markNow() + ejection)
    }

    private fun isAhead(until: AtomicReference<ComparableTimeMark?>): Boolean = until.load()?.hasNotPassedNow() == true

    private companion object {
        private val RETENTION: Duration = 10.minutes
    }
}
