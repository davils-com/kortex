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

package com.davils.kortex.store.internal.replication

import com.davils.kortex.raft.LogIndex
import com.davils.kortex.raft.StateMachine
import kotlinx.io.bytestring.ByteString
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi

internal class Replica : StateMachine {
    private val store: AtomicReference<ReplicatedStore?> = AtomicReference(null)

    fun bind(replicated: ReplicatedStore) {
        store.store(replicated)
    }

    override suspend fun apply(index: LogIndex, command: ByteString): ByteString = bound().apply(command)

    override suspend fun snapshot(): ByteString = bound().snapshot()

    override suspend fun restore(snapshot: ByteString) {
        bound().restore(snapshot)
    }

    private fun bound(): ReplicatedStore = checkNotNull(store.load()) { "The store of the group did not start" }
}
