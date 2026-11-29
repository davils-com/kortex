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

package com.davils.kortex.raft.internal

import com.davils.kortex.raft.Entry
import com.davils.kortex.raft.HardState
import com.davils.kortex.raft.LogIndex
import com.davils.kortex.raft.LogStore
import com.davils.kortex.raft.Snapshot
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class MemoryStore : LogStore {
    private val mutex: Mutex = Mutex()
    private val entries: MutableList<Entry> = mutableListOf()
    private var state: HardState = HardState.INITIAL
    private var snapshot: Snapshot? = null

    override suspend fun read(): List<Entry> = mutex.withLock { entries.toList() }

    override suspend fun write(entries: List<Entry>) {
        val first = entries.firstOrNull()?.index ?: return
        mutex.withLock {
            this.entries.removeAll { entry -> entry.index >= first }
            this.entries += entries
        }
    }

    override suspend fun compact(through: LogIndex) {
        mutex.withLock { entries.removeAll { entry -> entry.index <= through } }
    }

    suspend fun write(state: HardState) {
        mutex.withLock { this.state = state }
    }

    suspend fun write(snapshot: Snapshot) {
        mutex.withLock { this.snapshot = snapshot }
    }

    suspend fun hardState(): HardState = mutex.withLock { state }

    suspend fun snapshot(): Snapshot? = mutex.withLock { snapshot }
}
