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

package com.davils.kortex.controlplane.internal.controller

import com.davils.kortex.controlplane.ControlPlaneEvent
import kotlin.time.ComparableTimeMark
import kotlin.time.Duration
import kotlin.time.TimeSource

internal class Panic(
    private val policy: DampeningPolicy,
    private val timeSource: TimeSource.WithComparableMarks,
    private val report: (ControlPlaneEvent) -> Unit,
) {
    private val left: ArrayDeque<Count> = ArrayDeque()
    private var last: Int? = null
    private var span: Duration = policy.lossSpan
    private var until: ComparableTimeMark? = null

    fun begin() {
        left.clear()
        last = null
        span = policy.lossSpan
        until = null
    }

    fun isHolding(ready: Int, known: Int, longestTtl: Duration): Boolean {
        span = span.coerceAtLeast(longestTtl)
        val highest = highestOf(ready = ready, before = last ?: known)
        last = ready
        val isLost = Dampening.isPanic(previousReady = highest, ready = ready, policy = policy)
        if (isLost) entered(ready = ready, highest = highest)
        val isOver = until?.hasPassedNow() == true
        if (isOver) {
            until = null
            report(ControlPlaneEvent.PanicExited)
        }
        return until != null
    }

    private fun highestOf(ready: Int, before: Int): Int {
        while (left.isNotEmpty() && left.last().ready <= before) left.removeLast()
        left.addLast(Count(ready = before, at = timeSource.markNow()))
        while (left.isNotEmpty() && left.first().at.elapsedNow() > span) left.removeFirst()
        return left.first().ready.coerceAtLeast(ready)
    }

    private fun entered(ready: Int, highest: Int) {
        if (until == null) report(ControlPlaneEvent.PanicEntered(ready = ready, previous = highest))
        until = timeSource.markNow() + policy.panicHold
        left.clear()
    }

    private class Count(val ready: Int, val at: ComparableTimeMark)
}
