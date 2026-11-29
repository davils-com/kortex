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
import com.davils.kortex.raft.Term

internal class Elections(private val node: NodeState, private val replication: Replication) {
    fun tick() {
        node.electionElapsed += 1
        val isDue = node.isPromotable && node.electionElapsed >= node.electionTimeout
        if (isDue) campaign(isPre = true, isTransfer = false)
    }

    fun campaign(isPre: Boolean, isTransfer: Boolean) {
        node.clearLeadership()
        node.leader = null
        node.resetTimers()
        node.role = Role.PreCandidate.takeIf { isPre } ?: Role.Candidate
        if (!isPre) {
            node.term += 1
            node.vote = node.id
        }
        val asked = Term(node.term + (1L.takeIf { isPre } ?: 0L))
        record(voter = node.id, isGranted = true, isPre = isPre)
        node.membership.voters.filter { voter -> voter != node.id }.forEach { voter ->
            node.send(requestOf(voter = voter, asked = asked, isPre = isPre, isTransfer = isTransfer))
        }
    }

    fun onPreVote(message: Message.PreVote) {
        val isGranted = isGrantable(
            from = message.from,
            term = message.term.value,
            lastIndex = message.lastIndex,
            lastTerm = message.lastTerm,
        )
        val term = Term(message.term.value.takeIf { isGranted } ?: node.term)
        node.send(Message.PreVoteResponse(from = node.id, to = message.from, term = term, isGranted = isGranted))
    }

    fun onVote(message: Message.Vote) {
        val isGranted = isGrantable(
            from = message.from,
            term = message.term.value,
            lastIndex = message.lastIndex,
            lastTerm = message.lastTerm,
        )
        if (isGranted) {
            node.vote = message.from
            node.electionElapsed = 0
        }
        node.send(
            Message.VoteResponse(from = node.id, to = message.from, term = node.currentTerm, isGranted = isGranted),
        )
    }

    fun onTimeoutNow() {
        if (node.isPromotable) campaign(isPre = false, isTransfer = true)
    }

    fun onResponse(from: NodeId, isGranted: Boolean, isPre: Boolean) {
        val expected = Role.PreCandidate.takeIf { isPre } ?: Role.Candidate
        if (node.role != expected || from !in node.membership.voters) return
        record(voter = from, isGranted = isGranted, isPre = isPre)
    }

    private fun record(voter: NodeId, isGranted: Boolean, isPre: Boolean) {
        node.votes[voter] = isGranted
        val granted = node.votes.count { (_, vote) -> vote }
        val rejected = node.votes.size - granted
        val quorum = node.membership.quorum
        val isWon = granted >= quorum
        val isLost = node.membership.voters.size - rejected < quorum
        if (isWon && isPre) campaign(isPre = false, isTransfer = false)
        if (isWon && !isPre) replication.becomeLeader()
        if (isLost) node.becomeFollower(node.term, null)
    }

    private fun isGrantable(from: NodeId, term: Long, lastIndex: LogIndex, lastTerm: Term): Boolean {
        val isUnbound = node.vote == null && node.leader == null
        val isFresh = node.vote == from || isUnbound || term > node.term
        return isFresh && node.log.isUpToDate(index = lastIndex.value, term = lastTerm.value)
    }

    private fun requestOf(voter: NodeId, asked: Term, isPre: Boolean, isTransfer: Boolean): Message {
        val lastIndex = LogIndex(node.log.lastIndex)
        val lastTerm = Term(node.log.lastTerm)
        if (isPre) {
            return Message.PreVote(
                from = node.id,
                to = voter,
                term = asked,
                lastIndex = lastIndex,
                lastTerm = lastTerm,
            )
        }
        return Message.Vote(
            from = node.id,
            to = voter,
            term = asked,
            lastIndex = lastIndex,
            lastTerm = lastTerm,
            isTransfer = isTransfer,
        )
    }
}
