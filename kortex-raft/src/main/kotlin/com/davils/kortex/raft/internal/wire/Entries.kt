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

import com.davils.kortex.raft.Entry
import com.davils.kortex.raft.LogIndex
import com.davils.kortex.raft.Membership
import com.davils.kortex.raft.MembershipChange
import com.davils.kortex.raft.NodeId
import com.davils.kortex.raft.Payload
import com.davils.kortex.raft.Term
import kotlinx.io.bytestring.ByteString

private const val EMPTY: Int = 0
private const val COMMAND: Int = 1
private const val ADD_LEARNER: Int = 2
private const val PROMOTE: Int = 3
private const val REMOVE: Int = 4
private const val MEMBERS: Int = 5

private val payloads: Map<Int, (WireEntry) -> Payload?> = mapOf(
    EMPTY to { _ -> Payload.Empty },
    COMMAND to { wire -> wire.data?.let { data -> Payload.Command(ByteString(data)) } },
    ADD_LEARNER to { wire -> Payload.Change(MembershipChange.AddLearner(NodeId(wire.node))) },
    PROMOTE to { wire -> Payload.Change(MembershipChange.Promote(NodeId(wire.node))) },
    REMOVE to { wire -> Payload.Change(MembershipChange.Remove(NodeId(wire.node))) },
    MEMBERS to { wire -> Payload.Members(membershipOf(voters = wire.voters, learners = wire.learners)) },
)

internal fun wireOf(entry: Entry): WireEntry {
    val index = entry.index.value
    val term = entry.term.value
    return when (val payload = entry.payload) {
        Payload.Empty -> WireEntry(index = index, term = term, kind = EMPTY)

        is Payload.Command -> WireEntry(index = index, term = term, kind = COMMAND, data = payload.data.toByteArray())

        is Payload.Change -> changeOf(index = index, term = term, change = payload.change)

        is Payload.Members -> WireEntry(
            index = index,
            term = term,
            kind = MEMBERS,
            voters = payload.membership.voters.map(NodeId::value),
            learners = payload.membership.learners.map(NodeId::value),
        )
    }
}

internal fun entryOf(wire: WireEntry): Entry {
    val payload = checkNotNull(payloads[wire.kind]?.invoke(wire)) { "An entry of an unknown kind" }
    return Entry(index = LogIndex(wire.index), term = Term(wire.term), payload = payload)
}

internal fun membershipOf(voters: List<Long>, learners: List<Long>): Membership =
    Membership(voters = voters.map(::NodeId).toSet(), learners = learners.map(::NodeId).toSet())

private fun changeOf(index: Long, term: Long, change: MembershipChange): WireEntry {
    val kind = when (change) {
        is MembershipChange.AddLearner -> ADD_LEARNER
        is MembershipChange.Promote -> PROMOTE
        is MembershipChange.Remove -> REMOVE
    }
    return WireEntry(index = index, term = term, kind = kind, node = change.node.value)
}
