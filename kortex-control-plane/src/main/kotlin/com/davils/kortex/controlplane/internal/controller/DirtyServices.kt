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

import kotlinx.collections.immutable.PersistentSet
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.time.Duration

internal class DirtyServices(private val most: Int = MOST) {
    private val marked: AtomicReference<PersistentSet<String>?> = AtomicReference(persistentSetOf())
    private val wakes: Channel<Unit> = Channel(Channel.CONFLATED)

    fun mark(service: String?) {
        var isDone = false
        while (!isDone) {
            val current = marked.load()
            val added = service?.let { name -> current?.adding(name) }
            val next = added?.takeIf { set -> set.size <= most }
            isDone = marked.compareAndSet(expectedValue = current, newValue = next)
        }
        wakes.trySend(Unit)
    }

    suspend fun next(timeout: Duration): Set<String>? {
        val isWoken = withTimeoutOrNull(timeout) { wakes.receive() } != null
        val taken = marked.exchange(persistentSetOf())
        return taken.takeIf { isWoken }
    }

    private companion object {
        private const val MOST: Int = 1_024
    }
}
