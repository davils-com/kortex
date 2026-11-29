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

import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.store.KeyRange
import com.davils.kortex.store.Revision
import com.davils.kortex.store.StoreFailure
import com.davils.kortex.store.WatchEvent
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal class Serialized(private val engine: Engine) {
    private val mutex: Mutex = Mutex()

    val isOpen: Boolean get() = !engine.isClosed

    suspend fun <T> locked(block: Engine.() -> Outcome<T, StoreFailure>): Outcome<T, StoreFailure> =
        mutex.withLock { Outcome.Failure(StoreFailure.Closed).takeIf { engine.isClosed } ?: engine.block() }

    suspend fun <T> read(block: Engine.() -> T): T = mutex.withLock { engine.block() }

    fun watch(range: KeyRange, startRevision: Revision?, isPreviousReturned: Boolean): Flow<WatchEvent> = flow {
        val opening = read { open(range.bounds(), startRevision, isPreviousReturned) }
        when (opening) {
            is Opening.Refused -> emit(WatchEvent.Cancelled(opening.failure))
            is Opening.Opened -> follow(opening)
        }
    }

    private suspend fun FlowCollector<WatchEvent>.follow(opened: Opening.Opened) {
        try {
            opened.replay.forEach { event -> emit(event) }
            for (event in opened.watcher.channel) emit(event)
            emit(WatchEvent.Cancelled(StoreFailure.Closed))
        } catch (ended: WatchEnded) {
            emit(WatchEvent.Cancelled(ended.failure))
        } finally {
            withContext(NonCancellable) { read { close(opened.watcher) } }
        }
    }
}
