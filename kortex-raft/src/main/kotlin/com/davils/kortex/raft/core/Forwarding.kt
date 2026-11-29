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

@file:OptIn(DavilsInternal::class)

package com.davils.kortex.raft.core

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.raft.Limits
import com.davils.kortex.raft.LogIndex
import com.davils.kortex.raft.Message
import com.davils.kortex.raft.Payload
import com.davils.kortex.raft.Role
import com.davils.kortex.raft.bytes
import kotlinx.io.bytestring.ByteString

internal class Forwarding(private val node: NodeState, private val replication: Replication) {
    fun forward(context: ByteString, payload: Payload.Command): Refusal? {
        val leader = node.leader?.takeIf { node.role != Role.Leader }
        val refusal = Refusal.TooLarge.takeIf { payload.bytes > Limits.MAX_ENTRY_BYTES }
            ?: Refusal.NotLeader.takeIf { leader == null }
        leader?.takeIf { refusal == null }?.let { to ->
            val propose = Message.Propose(
                from = node.id,
                to = to,
                term = node.currentTerm,
                context = context,
                command = payload.data,
            )
            node.send(propose)
        }
        return refusal
    }

    fun onPropose(message: Message.Propose) {
        val mark = node.outbox.size
        val index = replication.propose(Payload.Command(message.command)).getOrNull()
        node.outbox.add(mark, answerOf(message, index))
    }

    fun reject(message: Message.Propose) {
        node.send(answerOf(message, index = null))
    }

    fun onProposeResponse(message: Message.ProposeResponse) {
        node.forwards += Forward(
            context = message.context,
            index = message.index,
            term = message.term,
            isRejected = message.isRejected,
        )
    }

    private fun answerOf(message: Message.Propose, index: LogIndex?): Message = Message.ProposeResponse(
        from = node.id,
        to = message.from,
        term = node.currentTerm,
        context = message.context,
        index = index ?: LogIndex.ZERO,
        isRejected = index == null,
    )
}
