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

@file:OptIn(DavilsInternal::class)

package com.davils.kortex.raft.core

import com.davils.kore.core.annotation.DavilsInternal

internal class Progress(var match: Long, var next: Long, private val capacity: Int) {
    private val inflights: ArrayDeque<Long> = ArrayDeque()

    var state: ProgressState = ProgressState.Probe
        private set

    var isProbeSent: Boolean = false

    var isActive: Boolean = false

    var pendingSnapshot: Long = 0L
        private set

    var stalledTicks: Int = 0

    val isPaused: Boolean
        get() = when (state) {
            ProgressState.Probe -> isProbeSent
            ProgressState.Replicate -> inflights.size >= capacity
            ProgressState.Snapshot -> true
        }

    fun becomeProbe() {
        next = maxOf(a = match + 1, b = pendingSnapshot + 1)
        enter(ProgressState.Probe)
    }

    fun becomeReplicate() {
        next = match + 1
        enter(ProgressState.Replicate)
    }

    fun becomeSnapshot(index: Long) {
        enter(ProgressState.Snapshot)
        pendingSnapshot = index
    }

    fun maybeUpdate(index: Long): Boolean {
        val isUpdated = match < index
        if (isUpdated) {
            match = index
            isProbeSent = false
        }
        next = maxOf(a = next, b = index + 1)
        return isUpdated
    }

    fun sent(last: Long?) {
        val isReplicating = state == ProgressState.Replicate
        if (isReplicating && last != null) {
            next = last + 1
            inflights.addLast(last)
        }
        if (state == ProgressState.Probe) isProbeSent = true
    }

    fun freeTo(index: Long) {
        while (inflights.firstOrNull()?.let { last -> last <= index } == true) inflights.removeFirst()
    }

    fun freeFirst() {
        inflights.removeFirstOrNull()
    }

    fun maybeDecreaseTo(rejected: Long, hint: Long): Boolean {
        val isReplicating = state == ProgressState.Replicate
        val isStaleAck = isReplicating && rejected <= match
        val isStaleProbe = !isReplicating && next - 1 != rejected
        val isStale = isStaleAck || isStaleProbe
        if (isStale) return false
        next = maxOf(a = minOf(a = rejected, b = hint + 1), b = match + 1)
        isProbeSent = false
        return true
    }

    private fun enter(target: ProgressState) {
        state = target
        isProbeSent = false
        pendingSnapshot = 0L
        stalledTicks = 0
        inflights.clear()
    }
}
