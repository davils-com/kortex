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
import com.davils.kore.core.random.Entropy
import com.davils.kortex.raft.Entry
import com.davils.kortex.raft.HardState
import com.davils.kortex.raft.LogIndex
import com.davils.kortex.raft.Membership
import com.davils.kortex.raft.Message
import com.davils.kortex.raft.NodeId
import com.davils.kortex.raft.Payload
import com.davils.kortex.raft.Role
import com.davils.kortex.raft.Snapshot
import com.davils.kortex.raft.Term

internal class NodeState(
    val id: NodeId,
    val settings: CoreSettings,
    private val entropy: Entropy,
    restored: Restored,
    initial: Membership,
) {
    private val isBootstrapping: Boolean = restored.isEmpty && initial.voters.isNotEmpty()
    private val started: Restored = bootstrapOf(initial).takeIf { isBootstrapping } ?: restored

    val log: RaftLog = RaftLog(started, isKept = !isBootstrapping)
    val outbox: MutableList<Message> = mutableListOf()

    val forwards: MutableList<Forward> = mutableListOf()
    val readStates: MutableList<ReadState> = mutableListOf()
    val progress: MutableMap<NodeId, Progress> = linkedMapOf()
    val votes: MutableMap<NodeId, Boolean> = linkedMapOf()
    val reads: ArrayDeque<ReadRequest> = ArrayDeque()
    val waitingReads: MutableList<ReadRequest> = mutableListOf()

    var term: Long = started.hardState.term.value
    var vote: NodeId? = started.hardState.vote
    var role: Role = Role.Follower
    var leader: NodeId? = null
    var membership: Membership = restored.snapshot?.membership ?: initial
    var electionElapsed: Int = 0
    var heartbeatElapsed: Int = 0
    var electionTimeout: Int = randomTimeout()
    var transferee: NodeId? = null
    var pendingChange: Long = 0L
    var snapshot: Snapshot? = restored.snapshot
    var snapshotToApply: Snapshot? = null
    var keptHardState: HardState = restored.hardState

    val currentTerm: Term get() = Term(term)

    val isPromotable: Boolean get() = id in membership.voters

    val isInLease: Boolean get() = leader != null && electionElapsed < settings.electionTicks

    val isCommittedInTerm: Boolean get() = log.termOf(log.committed) == term

    val others: List<NodeId> get() = membership.members.filter { member -> member != id }

    fun hardState(): HardState = HardState(term = currentTerm, vote = vote, commit = LogIndex(log.committed))

    fun send(message: Message) {
        outbox += message
    }

    fun becomeFollower(newTerm: Long, newLeader: NodeId?) {
        if (newTerm != term) vote = null
        term = newTerm
        role = Role.Follower
        leader = newLeader
        clearLeadership()
        resetTimers()
    }

    fun clearLeadership() {
        progress.clear()
        votes.clear()
        reads.clear()
        waitingReads.clear()
        transferee = null
    }

    fun resetTimers() {
        electionElapsed = 0
        heartbeatElapsed = 0
        electionTimeout = randomTimeout()
    }

    private fun bootstrapOf(members: Membership): Restored {
        val first = Entry(index = LogIndex(1L), term = Term(1L), payload = Payload.Members(members))
        val state = HardState(term = Term(1L), vote = null, commit = LogIndex(1L))
        return Restored(hardState = state, snapshot = null, entries = listOf(first))
    }

    private fun randomTimeout(): Int = settings.electionTicks + entropy.nextInt(settings.electionTicks)
}
