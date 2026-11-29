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

import com.davils.kortex.raft.LogIndex
import com.davils.kortex.raft.Message
import com.davils.kortex.raft.NodeId
import com.davils.kortex.raft.Term
import kotlinx.io.bytestring.ByteString

private const val PRE_VOTE: Int = 0
private const val PRE_VOTE_RESPONSE: Int = 1
private const val VOTE: Int = 2
private const val VOTE_RESPONSE: Int = 3
private const val APPEND: Int = 4
private const val APPEND_RESPONSE: Int = 5
private const val HEARTBEAT: Int = 6
private const val HEARTBEAT_RESPONSE: Int = 7
private const val TIMEOUT_NOW: Int = 8
private const val READ_INDEX: Int = 9
private const val READ_INDEX_RESPONSE: Int = 10
private const val PROPOSE: Int = 11
private const val PROPOSE_RESPONSE: Int = 12

private val readers: Map<Int, (WireMessage, NodeId, NodeId, Term) -> Message?> = mapOf(
    PRE_VOTE to { wire, from, to, term ->
        Message.PreVote(
            from = from,
            to = to,
            term = term,
            lastIndex = LogIndex(wire.index),
            lastTerm = Term(wire.logTerm),
        )
    },
    PRE_VOTE_RESPONSE to { wire, from, to, term ->
        Message.PreVoteResponse(from = from, to = to, term = term, isGranted = wire.isFlagged)
    },
    VOTE to { wire, from, to, term ->
        Message.Vote(
            from = from,
            to = to,
            term = term,
            lastIndex = LogIndex(wire.index),
            lastTerm = Term(wire.logTerm),
            isTransfer = wire.isFlagged,
        )
    },
    VOTE_RESPONSE to { wire, from, to, term ->
        Message.VoteResponse(
            from = from,
            to = to,
            term = term,
            isGranted = wire.isFlagged,
        )
    },
    APPEND to { wire, from, to, term ->
        Message.Append(
            from = from,
            to = to,
            term = term,
            prevIndex = LogIndex(wire.index),
            prevTerm = Term(wire.logTerm),
            entries = wire.entries.map(::entryOf),
            commit = LogIndex(wire.commit),
        )
    },
    APPEND_RESPONSE to { wire, from, to, term ->
        Message.AppendResponse(
            from = from,
            to = to,
            term = term,
            isRejected = wire.isFlagged,
            index = LogIndex(wire.index),
            hint = LogIndex(wire.hint),
        )
    },
    HEARTBEAT to { wire, from, to, term ->
        Message.Heartbeat(
            from = from,
            to = to,
            term = term,
            commit = LogIndex(wire.commit),
            context = wire.context?.let(::ByteString),
        )
    },
    HEARTBEAT_RESPONSE to { wire, from, to, term ->
        Message.HeartbeatResponse(from = from, to = to, term = term, context = wire.context?.let(::ByteString))
    },
    TIMEOUT_NOW to { _, from, to, term -> Message.TimeoutNow(from = from, to = to, term = term) },
    READ_INDEX to { wire, from, to, term ->
        wire.context?.let { context ->
            Message.ReadIndex(
                from = from,
                to = to,
                term = term,
                context = ByteString(context),
            )
        }
    },
    READ_INDEX_RESPONSE to { wire, from, to, term ->
        wire.context?.let { context ->
            Message.ReadIndexResponse(
                from = from,
                to = to,
                term = term,
                context = ByteString(context),
                index = LogIndex(wire.index),
            )
        }
    },
    PROPOSE to { wire, from, to, term ->
        val context = checkNotNull(wire.context) { "A proposal without its context" }
        val command = checkNotNull(wire.data) { "A proposal without its command" }
        Message.Propose(from = from, to = to, term = term, context = ByteString(context), command = ByteString(command))
    },
    PROPOSE_RESPONSE to { wire, from, to, term ->
        wire.context?.let { context ->
            Message.ProposeResponse(
                from = from,
                to = to,
                term = term,
                context = ByteString(context),
                index = LogIndex(wire.index),
                isRejected = wire.isFlagged,
            )
        }
    },
)

internal fun messageOf(wire: WireMessage): Message? {
    val reader = readers[wire.kind] ?: return null
    return reader(wire, NodeId(wire.from), NodeId(wire.to), Term(wire.term))
}

internal fun wireOf(message: Message): WireMessage? = when (message) {
    is Message.PreVote -> message.wire(
        kind = PRE_VOTE,
        index = message.lastIndex.value,
        logTerm = message.lastTerm.value,
    )

    is Message.PreVoteResponse -> message.wire(kind = PRE_VOTE_RESPONSE, isFlagged = message.isGranted)

    is Message.Vote -> message.wire(
        kind = VOTE,
        index = message.lastIndex.value,
        logTerm = message.lastTerm.value,
        isFlagged = message.isTransfer,
    )

    is Message.VoteResponse -> message.wire(kind = VOTE_RESPONSE, isFlagged = message.isGranted)

    is Message.Append -> message.wire(
        kind = APPEND,
        index = message.prevIndex.value,
        logTerm = message.prevTerm.value,
        commit = message.commit.value,
        entries = message.entries.map(::wireOf),
    )

    is Message.AppendResponse -> message.wire(
        kind = APPEND_RESPONSE,
        index = message.index.value,
        isFlagged = message.isRejected,
        hint = message.hint.value,
    )

    is Message.Heartbeat -> message.wire(
        kind = HEARTBEAT,
        commit = message.commit.value,
        context = message.context?.toByteArray(),
    )

    is Message.HeartbeatResponse -> message.wire(kind = HEARTBEAT_RESPONSE, context = message.context?.toByteArray())

    is Message.TimeoutNow -> message.wire(kind = TIMEOUT_NOW)

    is Message.ReadIndex -> message.wire(kind = READ_INDEX, context = message.context.toByteArray())

    is Message.ReadIndexResponse -> message.wire(
        kind = READ_INDEX_RESPONSE,
        index = message.index.value,
        context = message.context.toByteArray(),
    )

    is Message.Propose -> message.wire(
        kind = PROPOSE,
        context = message.context.toByteArray(),
        data = message.command.toByteArray(),
    )

    is Message.ProposeResponse -> message.wire(
        kind = PROPOSE_RESPONSE,
        index = message.index.value,
        isFlagged = message.isRejected,
        context = message.context.toByteArray(),
    )

    is Message.InstallSnapshot -> null
}

private fun Message.wire(
    kind: Int,
    index: Long = 0L,
    logTerm: Long = 0L,
    isFlagged: Boolean = false,
    commit: Long = 0L,
    hint: Long = 0L,
    entries: List<WireEntry> = emptyList(),
    context: ByteArray? = null,
    data: ByteArray? = null,
): WireMessage = WireMessage(
    kind = kind,
    from = from.value,
    to = to.value,
    term = term.value,
    index = index,
    logTerm = logTerm,
    isFlagged = isFlagged,
    commit = commit,
    hint = hint,
    entries = entries,
    context = context,
    data = data,
)
