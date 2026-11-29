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
import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.raft.Entry
import com.davils.kortex.raft.Limits
import com.davils.kortex.raft.LogIndex
import com.davils.kortex.raft.MembershipChange
import com.davils.kortex.raft.Message
import com.davils.kortex.raft.NodeId
import com.davils.kortex.raft.Payload
import com.davils.kortex.raft.Role
import com.davils.kortex.raft.Term
import com.davils.kortex.raft.bytes

internal class Replication(private val node: NodeState, private val reads: Reads) {
    private val log: RaftLog get() = node.log

    fun becomeLeader() {
        node.clearLeadership()
        node.role = Role.Leader
        node.leader = node.id
        node.resetTimers()
        node.membership.members.forEach(::track)
        append(Payload.Empty)
        node.pendingChange = log.lastIndex
        broadcastAppend()
    }

    fun propose(payload: Payload): Outcome<LogIndex, Refusal> {
        val refusal = refusalOf(payload) ?: return Outcome.Success(proposed(payload))
        return Outcome.Failure(refusal)
    }

    fun transfer(to: NodeId): Refusal? {
        val target = to.takeIf { candidate -> candidate != node.id && candidate in node.membership.voters }
        val refusal =
            Refusal.NotLeader.takeIf { node.role != Role.Leader } ?: Refusal.InvalidChange.takeIf { target == null }
        if (refusal != null || node.transferee == to) return refusal
        node.transferee = to
        node.electionElapsed = 0
        val isCaughtUp = node.progress.getValue(to).match == log.lastIndex
        if (isCaughtUp) sendTimeoutNow(to)
        if (!isCaughtUp) sendAppend(to)
        return null
    }

    fun tick() {
        node.heartbeatElapsed += 1
        node.electionElapsed += 1
        node.progress.values
            .filter { progress -> progress.state == ProgressState.Snapshot }
            .forEach(::stall)
        if (node.electionElapsed >= node.settings.electionTicks) checkQuorum()
        val isBeating = node.role == Role.Leader && node.heartbeatElapsed >= node.settings.heartbeatTicks
        if (isBeating) {
            node.heartbeatElapsed = 0
            node.broadcastHeartbeat(null)
        }
    }

    fun onAppendResponse(message: Message.AppendResponse) {
        if (node.role != Role.Leader) return
        val progress = node.progress.getValue(message.from)
        progress.isActive = true
        if (message.isRejected) rejected(progress, message)
        val isAccepted = !message.isRejected && message.index.value <= log.lastIndex
        if (isAccepted) accepted(progress, message)
    }

    private fun accepted(progress: Progress, message: Message.AppendResponse) {
        val isPausedBefore = progress.isPaused
        if (!progress.maybeUpdate(message.index.value)) return
        advanced(progress, message.index.value)
        if (maybeCommit()) broadcastAppend()
        if (isPausedBefore) sendAppend(message.from)
        fill(message.from, progress)
        val isTransferring = message.from == node.transferee && progress.match == log.lastIndex
        if (isTransferring) sendTimeoutNow(message.from)
    }

    fun onHeartbeatResponse(message: Message.HeartbeatResponse) {
        if (node.role != Role.Leader) return
        val progress = node.progress.getValue(message.from)
        progress.isActive = true
        progress.isProbeSent = false
        if (progress.state == ProgressState.Replicate && progress.isPaused) progress.freeFirst()
        if (progress.match < log.lastIndex) sendAppend(message.from)
        message.context?.let { context -> reads.ack(context = context, from = message.from) }
    }

    fun onMembershipApplied(change: MembershipChange) {
        val isLeading = node.role == Role.Leader
        if (isLeading && change is MembershipChange.AddLearner) track(change.node)
        if (change is MembershipChange.Remove) node.progress.remove(change.node)
        if (node.transferee == change.node) node.transferee = null
        val isRemoved = change is MembershipChange.Remove && change.node == node.id
        if (isLeading && isRemoved) node.becomeFollower(node.term, null)
        if (node.role == Role.Leader && maybeCommit()) broadcastAppend()
    }

    fun maybeCommit(): Boolean {
        val voters = node.membership.voters
        val matches = voters.map { voter -> node.progress.getValue(voter).match }
        val quorumIndex = matches.sortedDescending()[node.membership.quorum - 1]
        val isCommitted = log.maybeCommit(index = quorumIndex, term = node.term)
        if (isCommitted && node.isCommittedInTerm) reads.release()
        return isCommitted
    }

    private fun refusalOf(payload: Payload): Refusal? {
        val change = (payload as? Payload.Change)?.change
        val size = payload.bytes
        val isChangePending = change != null && node.pendingChange > log.applied
        val isChangeRefused = change != null && !node.membership.accepts(change)
        val isChangeInvalid = isChangeRefused || payload is Payload.Members
        return Refusal.NotLeader.takeIf { node.role != Role.Leader }
            ?: Refusal.TransferInProgress.takeIf { node.transferee != null }
            ?: Refusal.TooLarge.takeIf { size > Limits.MAX_ENTRY_BYTES }
            ?: Refusal.ChangePending.takeIf { isChangePending }
            ?: Refusal.InvalidChange.takeIf { isChangeInvalid }
    }

    private fun proposed(payload: Payload): LogIndex {
        val index = append(payload)
        if (payload is Payload.Change) node.pendingChange = index.value
        broadcastAppend()
        return index
    }

    private fun append(payload: Payload): LogIndex {
        val index = LogIndex(log.lastIndex + 1)
        log.append(Entry(index = index, term = node.currentTerm, payload = payload))
        node.progress.getValue(node.id).maybeUpdate(index.value)
        maybeCommit()
        return index
    }

    private fun track(member: NodeId) {
        val match = log.lastIndex.takeIf { member == node.id } ?: 0L
        node.progress[member] = Progress(match = match, next = log.lastIndex + 1, capacity = node.settings.maxInflight)
    }

    private fun broadcastAppend() {
        node.others.forEach(::sendAppend)
    }

    private fun sendAppend(to: NodeId) {
        val progress = node.progress.getValue(to).takeUnless { found -> found.isPaused } ?: return
        val prevIndex = progress.next - 1
        val prevTerm = log.termOf(prevIndex) ?: return sendSnapshot(to, progress)
        val entries = log.entriesFrom(
            start = progress.next,
            maxCount = node.settings.maxAppendEntries,
            maxBytes = node.settings.maxAppendBytes,
        )
        val message = Message.Append(
            from = node.id,
            to = to,
            term = node.currentTerm,
            prevIndex = LogIndex(prevIndex),
            prevTerm = Term(prevTerm),
            entries = entries,
            commit = LogIndex(log.committed),
        )
        node.send(message)
        progress.sent(entries.lastOrNull()?.run { index.value })
    }

    private fun sendSnapshot(to: NodeId, progress: Progress) {
        val snapshot = node.snapshot ?: return
        node.send(Message.InstallSnapshot(from = node.id, to = to, term = node.currentTerm, snapshot = snapshot))
        progress.becomeSnapshot(snapshot.index.value)
    }

    private fun sendTimeoutNow(to: NodeId) {
        node.send(Message.TimeoutNow(from = node.id, to = to, term = node.currentTerm))
    }

    private fun rejected(progress: Progress, message: Message.AppendResponse) {
        if (!progress.maybeDecreaseTo(rejected = message.index.value, hint = message.hint.value)) return
        if (progress.state == ProgressState.Replicate) progress.becomeProbe()
        sendAppend(message.from)
    }

    private fun advanced(progress: Progress, index: Long) {
        when (progress.state) {
            ProgressState.Probe -> progress.becomeReplicate()
            ProgressState.Snapshot -> if (progress.match >= progress.pendingSnapshot) progress.becomeProbe()
            ProgressState.Replicate -> progress.freeTo(index)
        }
    }

    private fun fill(to: NodeId, progress: Progress) {
        repeat(node.settings.maxInflight) {
            val isOpen =
                progress.state == ProgressState.Replicate && !progress.isPaused && progress.next <= log.lastIndex
            if (isOpen) sendAppend(to)
        }
    }

    private fun stall(progress: Progress) {
        progress.stalledTicks += 1
        if (progress.stalledTicks >= node.settings.electionTicks) progress.becomeProbe()
    }

    private fun isActive(voter: NodeId): Boolean {
        val progress = node.progress.getValue(voter)
        return voter == node.id || progress.isActive
    }

    private fun checkQuorum() {
        node.electionElapsed = 0
        node.transferee = null
        val active = node.membership.voters.count { voter -> isActive(voter) }
        node.progress.values.forEach { progress -> progress.isActive = false }
        if (active < node.membership.quorum) node.becomeFollower(node.term, null)
    }
}
