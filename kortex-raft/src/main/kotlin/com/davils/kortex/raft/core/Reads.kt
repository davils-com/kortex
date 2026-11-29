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
import com.davils.kortex.raft.LogIndex
import com.davils.kortex.raft.Message
import com.davils.kortex.raft.NodeId
import com.davils.kortex.raft.Role
import kotlinx.io.bytestring.ByteString

internal class Reads(private val node: NodeState) {
    fun read(context: ByteString, from: NodeId): Refusal? {
        val leader = node.leader?.takeIf { node.role != Role.Leader && from == node.id }
        leader?.let { to ->
            node.send(
                Message.ReadIndex(from = node.id, to = to, term = node.currentTerm, context = context),
            )
        }
        val isForwarded = leader != null
        if (node.role != Role.Leader) return Refusal.NotLeader.takeUnless { isForwarded }
        val request = ReadRequest(context = context, index = node.log.committed, from = from)
        if (node.isCommittedInTerm) admit(request)
        if (!node.isCommittedInTerm) node.waitingReads += request
        return null
    }

    fun onReadIndex(message: Message.ReadIndex) {
        if (node.role == Role.Leader) read(context = message.context, from = message.from)
    }

    fun ack(context: ByteString, from: NodeId) {
        val request = node.reads.firstOrNull { pending -> pending.context == context } ?: return
        if (from in node.membership.voters) request.acks += from
        if (request.acks.size < node.membership.quorum) return
        while (node.reads.isNotEmpty()) {
            val released = node.reads.removeFirst()
            respond(released, released.index)
            if (released === request) break
        }
    }

    fun release() {
        val waiting = node.waitingReads.toList()
        node.waitingReads.clear()
        waiting.forEach { request ->
            admit(
                ReadRequest(context = request.context, index = node.log.committed, from = request.from),
            )
        }
    }

    private fun admit(request: ReadRequest) {
        if (node.membership.voters == setOf(node.id)) return respond(request, request.index)
        request.acks += node.id
        node.reads.addLast(request)
        node.broadcastHeartbeat(request.context)
    }

    private fun respond(request: ReadRequest, index: Long) {
        if (request.from == node.id) {
            node.readStates += ReadState(context = request.context, index = LogIndex(index))
            return
        }
        node.send(
            Message.ReadIndexResponse(
                from = node.id,
                to = request.from,
                term = node.currentTerm,
                context = request.context,
                index = LogIndex(index),
            ),
        )
    }
}
