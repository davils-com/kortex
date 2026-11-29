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

package com.davils.kortex.raft.fixture

import com.davils.kortex.fixture.raft.KvMachine
import com.davils.kortex.raft.LogIndex
import com.davils.kortex.raft.StateMachine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.io.bytestring.ByteString

internal class Kv : StateMachine {
    private val mutex: Mutex = Mutex()
    private val machine: KvMachine = KvMachine()

    @Volatile
    private var view: ByteString = machine.snapshot()

    @Volatile
    var restores: Int = 0
        private set

    override suspend fun apply(index: LogIndex, command: ByteString): ByteString = mutex.withLock {
        machine.apply(command)
        view = machine.snapshot()
        command
    }

    override suspend fun snapshot(): ByteString = mutex.withLock { machine.snapshot() }

    override suspend fun restore(snapshot: ByteString) {
        mutex.withLock {
            restores += 1
            machine.restore(snapshot)
            view = machine.snapshot()
        }
    }

    fun valueOf(key: String): String? {
        val copy = KvMachine()
        copy.restore(view)
        return copy.valueOf(key)
    }
}
