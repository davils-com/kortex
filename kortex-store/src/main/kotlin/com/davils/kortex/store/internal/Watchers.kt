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

package com.davils.kortex.store.internal

import com.davils.kortex.store.Revision
import com.davils.kortex.store.StoreFailure

internal class Watchers(private val buffer: Int, val limit: Int) {
    private val open: MutableSet<Watcher> = linkedSetOf()

    val size: Int get() = open.size

    fun open(bounds: Bounds, start: Revision, isPreviousReturned: Boolean): Watcher? {
        if (open.size >= limit) return null
        val watcher = Watcher(
            bounds = bounds,
            start = start,
            isPreviousReturned = isPreviousReturned,
            capacity = buffer,
        )
        open += watcher
        return watcher
    }

    fun close(watcher: Watcher) {
        open -= watcher
    }

    fun dispatch(changes: List<Change>) {
        val behind = open.filterNot { watcher -> watcher.offer(changes) }
        behind.forEach { watcher -> end(watcher, StoreFailure.WatchOverflowed) }
    }

    fun closeAll() {
        open.forEach { watcher -> watcher.channel.close() }
        open.clear()
    }

    fun endAll(failure: StoreFailure) {
        open.forEach { watcher -> watcher.channel.close(WatchEnded(failure)) }
        open.clear()
    }

    private fun end(watcher: Watcher, failure: StoreFailure) {
        watcher.channel.close(WatchEnded(failure))
        open -= watcher
    }
}
