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

package com.davils.kortex.controlplane.internal.api

import com.davils.kortex.controlplane.ControlPlaneBuilder
import com.davils.kortex.controlplane.ControlPlaneEvent
import com.davils.kortex.controlplane.internal.registry.Change
import kotlinx.collections.immutable.PersistentSet
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toPersistentSet
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.transformWhile
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.plusAssign
import kotlin.time.ComparableTimeMark
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

internal class Watchers(
    private val maxPerInstance: Int = MAX_PER_INSTANCE,
    private val maxWatches: Int = ControlPlaneBuilder.DEFAULT_MAX_WATCHES,
    private val patience: Duration = PATIENCE,
    private val timeSource: TimeSource.WithComparableMarks = TimeSource.Monotonic,
    private val report: (ControlPlaneEvent) -> Unit = {},
) {
    private val held: ConcurrentHashMap<String, PersistentSet<WatchSlot>> = ConcurrentHashMap()
    private val total: AtomicInt = AtomicInt(0)
    private val reportedAt: AtomicReference<ComparableTimeMark?> = AtomicReference(null)

    private val closing: MutableStateFlow<Boolean> = MutableStateFlow(false)

    fun close() {
        closing.value = true
    }

    fun <T> bounded(changes: Flow<Change<T>>): Flow<Change<T>> {
        val ended = closing.filter { isClosing -> isClosing }.map { _ -> Change.Cancelled(revision = NONE) }
        val finished = flow {
            emitAll(changes)
            emit(Change.Cancelled(revision = NONE))
        }
        val merged = merge(finished, ended).buffer(Channel.RENDEZVOUS)
        return merged.transformWhile { change ->
            emit(change)
            change !is Change.Cancelled
        }
    }

    fun enter(service: String, instance: String): WatchSlot? {
        val slot = WatchSlot(service = service, instance = instance, entered = timeSource.markNow())
        var isShared = false
        var isAdmitted = false
        held.compute(service) { _, found ->
            val slots = found ?: persistentSetOf()
            val alive = slots.filterNot { other -> other.isAbandoned(patience) }.toPersistentSet()
            total += alive.size - slots.size
            isShared = isWithinShare(alive.size)
            isAdmitted = isShared &&
                !closing.value &&
                alive.count { other -> other.instance == instance } < maxPerInstance
            val next = alive.adding(slot).takeIf { isAdmitted } ?: alive
            total += next.size - alive.size
            next.takeUnless { left -> left.isEmpty() }
        }
        if (!isShared) refused(service)
        return slot.takeIf { isAdmitted }
    }

    fun leave(slot: WatchSlot) {
        held.computeIfPresent(slot.service) { _, slots ->
            val left = slots.removing(slot)
            total += left.size - slots.size
            left.takeUnless { rest -> rest.isEmpty() }
        }
    }

    fun heldBy(service: String): Int = held[service]?.size ?: 0

    private fun isWithinShare(own: Int): Boolean {
        val taken = total.load()
        val half = (maxWatches + 1) / HALF
        val share = half.takeIf { taken < half } ?: (maxWatches + QUARTER - 1) / QUARTER
        return taken < maxWatches && own < share
    }

    private fun refused(service: String) {
        val last = reportedAt.load()
        val isDue = last == null || last.elapsedNow() >= REPORT_INTERVAL
        val isFirst = isDue && reportedAt.compareAndSet(expectedValue = last, newValue = timeSource.markNow())
        if (isFirst) report(ControlPlaneEvent.WatchLimitReached(service = service, limit = maxWatches))
    }

    companion object {
        const val MAX_PER_INSTANCE: Int = 16
        val PATIENCE: Duration = 30.seconds
        val REPORT_INTERVAL: Duration = 1.minutes
        private const val HALF: Int = 2
        private const val QUARTER: Int = 4
        private const val NONE: Long = 0L
    }
}
