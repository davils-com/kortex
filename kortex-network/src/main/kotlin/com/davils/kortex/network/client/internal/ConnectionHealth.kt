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

import kotlin.time.ComparableTimeMark
import kotlin.time.Duration
import kotlin.time.TimeSource

internal class ConnectionHealth(private val timeSource: TimeSource.WithComparableMarks) {
    private val lock: Any = Any()
    private var generation: Long? = null
    private var answered: ComparableTimeMark = timeSource.markNow()
    private var silentSince: ComparableTimeMark? = null

    fun answered(over: Long) {
        synchronized(lock) {
            generation = over
            answered = timeSource.markNow()
            silentSince = null
        }
    }

    fun isDead(over: Long, sent: ComparableTimeMark, limit: Duration): Boolean = synchronized(lock) {
        val since = silentSince ?: maxOf(a = sent, b = answered)
        val isEstablished = generation == over
        if (isEstablished) silentSince = since
        isEstablished && since.elapsedNow() >= limit
    }
}
