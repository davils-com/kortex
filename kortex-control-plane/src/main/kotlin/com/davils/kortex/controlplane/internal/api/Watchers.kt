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

package com.davils.kortex.controlplane.internal.api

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
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

internal class Watchers(
    private val maxPerInstance: Int = MAX_PER_INSTANCE,
    private val maxPerService: Int = MAX_PER_SERVICE,
    private val patience: Duration = PATIENCE,
    private val timeSource: TimeSource.WithComparableMarks = TimeSource.Monotonic,
) {
    private val held: ConcurrentHashMap<String, PersistentSet<WatchSlot>> = ConcurrentHashMap()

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
        var isAdmitted = false
        held.compute(service) { _, found ->
            val slots = found ?: persistentSetOf()
            val alive = slots.filterNot { other -> other.isAbandoned(patience) }.toPersistentSet()
            val isFree = alive.size < maxPerService
            isAdmitted = !closing.value &&
                isFree &&
                alive.count { other -> other.instance == instance } < maxPerInstance
            val next = alive.adding(slot).takeIf { isAdmitted } ?: alive
            next.takeUnless { left -> left.isEmpty() }
        }
        return slot.takeIf { isAdmitted }
    }

    fun leave(slot: WatchSlot) {
        held.computeIfPresent(slot.service) { _, slots ->
            slots.removing(slot).takeUnless { left -> left.isEmpty() }
        }
    }

    fun heldBy(service: String): Int = held[service]?.size ?: 0

    companion object {
        const val MAX_PER_INSTANCE: Int = 16
        const val MAX_PER_SERVICE: Int = 512
        val PATIENCE: Duration = 30.seconds
        private const val NONE: Long = 0L
    }
}
