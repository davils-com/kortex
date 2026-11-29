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

package com.davils.kortex.raft.internal.wire

import com.davils.kore.core.failure.contained
import com.davils.kortex.raft.Limits
import com.davils.kortex.raft.LogIndex
import com.davils.kortex.raft.Message
import com.davils.kortex.raft.NodeId
import com.davils.kortex.raft.Snapshot
import com.davils.kortex.raft.Term
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.io.bytestring.ByteString
import java.io.ByteArrayOutputStream

internal class Assembly {
    private val mutex: Mutex = Mutex()
    private val pending: MutableMap<Long, Pending> = hashMapOf()

    suspend fun accept(chunk: WireChunk): Message.InstallSnapshot? = mutex.withLock {
        val isFitting = chunk.total in 0L..Limits.MAX_SNAPSHOT_BYTES && chunk.offset + chunk.data.size <= chunk.total
        val current = pending.remove(chunk.from)?.takeIf { started -> started.isContinuedBy(chunk) }
        val candidate = current ?: Pending(chunk).takeIf { chunk.offset == 0L }
        candidate?.takeIf { isFitting }?.let { taken -> completed(taken, chunk) }
    }

    private fun completed(taken: Pending, chunk: WireChunk): Message.InstallSnapshot? {
        taken.bytes.write(chunk.data)
        val isComplete = taken.bytes.size().toLong() == chunk.total
        if (!isComplete) {
            pending[chunk.from] = taken
            return null
        }
        return contained { messageOf(taken) }.getOrNull()
    }

    private fun messageOf(done: Pending): Message.InstallSnapshot {
        val first = done.first
        val snapshot = Snapshot(
            index = LogIndex(first.index),
            term = Term(first.snapshotTerm),
            membership = membershipOf(voters = first.voters, learners = first.learners),
            data = ByteString(done.bytes.toByteArray()),
        )
        return Message.InstallSnapshot(
            from = NodeId(first.from),
            to = NodeId(first.to),
            term = Term(first.term),
            snapshot = snapshot,
        )
    }

    private class Pending(val first: WireChunk) {
        val bytes: ByteArrayOutputStream = ByteArrayOutputStream()

        fun isContinuedBy(chunk: WireChunk): Boolean = chunk.index == first.index &&
            chunk.snapshotTerm == first.snapshotTerm &&
            chunk.total == first.total &&
            chunk.offset == bytes.size().toLong()
    }
}
