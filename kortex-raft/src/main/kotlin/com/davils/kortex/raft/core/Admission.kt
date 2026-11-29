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
import com.davils.kortex.raft.Entry
import com.davils.kortex.raft.Limits
import com.davils.kortex.raft.Message
import com.davils.kortex.raft.bytes
import kotlinx.io.bytestring.ByteString

internal fun NodeState.admits(message: Message): Boolean {
    val isAddressed = message.to == id && message.from != id
    val isJoining = membership.members.isEmpty() && isFromLeader(message)
    val isKnown = message.from in membership.members || isJoining
    return isAddressed && isKnown && isWellFormed(message)
}

private fun isFromLeader(message: Message): Boolean =
    message is Message.Append || message is Message.Heartbeat || message is Message.InstallSnapshot

private fun isWellFormed(message: Message): Boolean = when (message) {
    is Message.PreVote -> message.lastTerm <= message.term
    is Message.Vote -> message.lastTerm <= message.term
    is Message.Append -> isWellFormed(message)
    is Message.Heartbeat -> isFitting(message.context)
    is Message.HeartbeatResponse -> isFitting(message.context)
    is Message.InstallSnapshot -> isWellFormed(message)
    is Message.ReadIndex -> isFitting(message.context)
    is Message.ReadIndexResponse -> isFitting(message.context)
    is Message.Propose -> isFitting(message.context) && message.command.size <= Limits.MAX_ENTRY_BYTES
    is Message.ProposeResponse -> isFitting(message.context)
    is Message.PreVoteResponse, is Message.VoteResponse, is Message.AppendResponse, is Message.TimeoutNow -> true
}

private fun isWellFormed(message: Message.Append): Boolean {
    val entries = message.entries
    val bytes = entries.sumOf(Entry::size)
    val isSized = entries.size <= Limits.MAX_APPEND_ENTRIES && bytes <= Limits.MAX_APPEND_BYTES + Limits.MAX_ENTRY_BYTES
    val terms = listOf(message.prevTerm.value) + entries.map { entry -> entry.term.value }
    val isOrdered = terms.zipWithNext().all { (before, after) -> before <= after } && terms.last() <= message.term.value
    val isContiguous = entries.withIndex().all { (offset, entry) ->
        entry.index.value ==
            message.prevIndex.value + offset + 1
    }
    val areCommandsFitting = entries.all { entry -> entry.payload.bytes <= Limits.MAX_ENTRY_BYTES }
    return isSized && isOrdered && isContiguous && areCommandsFitting
}

private fun isWellFormed(message: Message.InstallSnapshot): Boolean {
    val snapshot = message.snapshot
    val isSized = snapshot.data.size <= Limits.MAX_SNAPSHOT_BYTES
    return isSized && snapshot.term <= message.term && snapshot.membership.voters.isNotEmpty()
}

private fun isFitting(context: ByteString?): Boolean = context == null || context.size <= Limits.MAX_CONTEXT_BYTES
