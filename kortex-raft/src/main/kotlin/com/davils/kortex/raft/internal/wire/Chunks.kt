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

import com.davils.kortex.raft.Message
import com.davils.kortex.raft.NodeId
import kotlin.math.min

internal fun chunksOf(message: Message.InstallSnapshot, size: Int): List<WireChunk> {
    val snapshot = message.snapshot
    val data = snapshot.data.toByteArray()
    val offsets = 0 until maxOf(a = data.size, b = 1) step size
    return offsets.map { offset ->
        WireChunk(
            from = message.from.value,
            to = message.to.value,
            term = message.term.value,
            index = snapshot.index.value,
            snapshotTerm = snapshot.term.value,
            voters = snapshot.membership.voters.map(NodeId::value),
            learners = snapshot.membership.learners.map(NodeId::value),
            offset = offset.toLong(),
            total = data.size.toLong(),
            data = data.copyOfRange(fromIndex = offset, toIndex = min(a = offset + size, b = data.size)),
        )
    }
}
