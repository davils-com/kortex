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
import com.davils.kore.core.random.Entropy
import com.davils.kortex.raft.LogIndex
import com.davils.kortex.raft.Membership
import com.davils.kortex.raft.Message
import com.davils.kortex.raft.NodeId
import com.davils.kortex.raft.Payload
import com.davils.kortex.raft.Role
import com.davils.kortex.raft.Snapshot
import com.davils.kortex.raft.Term
import kotlinx.io.bytestring.ByteString

/**
 * The Raft algorithm of one member as a deterministic state machine without time, threads or I/O: its driver feeds
 * it ticks, messages and proposals and carries out every [Ready] it hands out. It campaigns with a pre-vote, keeps
 * its leadership only while a majority answers, replicates in a pipeline, confirms reads with ReadIndex, changes its
 * members one at a time, sends snapshots to members that lag behind the compaction and hands its leadership over on
 * request.
 *
 * A message is acted on only when it is addressed to this member, comes from one of its members and keeps the limits
 * of Raft; every other message is dropped. A member that joins with [Membership.EMPTY] accepts the leader that
 * replicates to it.
 *
 * Not thread-safe: one driver owns it.
 *
 * @param id the identity of the member.
 * @param settings the timing and the limits.
 * @param entropy the randomness that spreads the elections.
 * @param restored what the member kept before it stopped.
 * @param initial the members when nothing was kept, the same for every member of a new group.
 * @since 1.0.0
 */
@DavilsInternal
public class RaftCore(
    id: NodeId,
    settings: CoreSettings,
    entropy: Entropy,
    restored: Restored,
    initial: Membership,
) {
    private val node: NodeState = NodeState(
        id = id,
        settings = settings,
        entropy = entropy,
        restored = restored,
        initial = initial,
    )
    private val reads: Reads = Reads(node)
    private val replication: Replication = Replication(node, reads)
    private val elections: Elections = Elections(node, replication)
    private val following: Following = Following(node)
    private val forwarding: Forwarding = Forwarding(node, replication)

    /**
     * The identity of the member.
     *
     * @since 1.0.0
     */
    public val id: NodeId get() = node.id

    /**
     * The role in the current term.
     *
     * @since 1.0.0
     */
    public val role: Role get() = node.role

    /**
     * The leader of the current term as far as the member knows, or null.
     *
     * @since 1.0.0
     */
    public val leader: NodeId? get() = node.leader

    /**
     * The current term.
     *
     * @since 1.0.0
     */
    public val term: Term get() = node.currentTerm

    /**
     * The members as applied.
     *
     * @since 1.0.0
     */
    public val membership: Membership get() = node.membership

    /**
     * The highest committed position the member knows.
     *
     * @since 1.0.0
     */
    public val commit: LogIndex get() = LogIndex(node.log.committed)

    /**
     * The highest position handed out to be applied.
     *
     * @since 1.0.0
     */
    public val applied: LogIndex get() = LogIndex(node.log.applied)

    /**
     * The position of the last entry.
     *
     * @since 1.0.0
     */
    public val lastIndex: LogIndex get() = LogIndex(node.log.lastIndex)

    /**
     * The position of the newest snapshot, or 0.
     *
     * @since 1.0.0
     */
    public val snapshotIndex: LogIndex get() = LogIndex(node.log.offset)

    /**
     * The newest snapshot, taken here or installed from the leader, or null.
     *
     * @since 1.0.0
     */
    public val snapshot: Snapshot? get() = node.snapshot

    /**
     * Whether the member has something for its driver to do.
     *
     * @since 1.0.0
     */
    public val hasReady: Boolean get() = !ready().isEmpty

    /**
     * Moves the clock of the member on by one tick.
     *
     * @since 1.0.0
     */
    public fun tick() {
        if (node.role == Role.Leader) replication.tick()
        if (node.role != Role.Leader) elections.tick()
    }

    /**
     * Acts on a message of a peer.
     *
     * @param message the message.
     * @return whether the message was acted on; false when it was dropped.
     * @since 1.0.0
     */
    public fun step(message: Message): Boolean {
        if (!node.admits(message)) return false
        val isCurrent = observe(message)
        if (isCurrent) dispatch(message)
        return isCurrent
    }

    /**
     * Proposes a command or a change of the members.
     *
     * @param payload the command or the change.
     * @return the position of the entry, or why it was refused.
     * @since 1.0.0
     */
    public fun propose(payload: Payload): Outcome<LogIndex, Refusal> = replication.propose(payload)

    /**
     * Hands a command to the leader when this member follows one; the answer comes in [Ready.forwards].
     *
     * @param context the proposal, at most [com.davils.kortex.raft.Limits.MAX_CONTEXT_BYTES], unique among the
     * proposals in flight.
     * @param payload the command.
     * @return null when the command was sent to the leader, or [Refusal.NotLeader] when this member knows none.
     * @since 1.0.0
     */
    public fun forward(context: ByteString, payload: Payload.Command): Refusal? = forwarding.forward(context, payload)

    /**
     * Asks for the position a read must wait for; a follower forwards it to its leader.
     *
     * @param context the read, at most [com.davils.kortex.raft.Limits.MAX_CONTEXT_BYTES], unique among the reads in
     * flight.
     * @return null when the read was taken, or why it was refused.
     * @since 1.0.0
     */
    public fun read(context: ByteString): Refusal? = reads.read(context = context, from = node.id)

    /**
     * Hands the leadership to a voter once it holds every entry.
     *
     * @param to the voter.
     * @return null when the transfer began, or why it was refused.
     * @since 1.0.0
     */
    public fun transfer(to: NodeId): Refusal? = replication.transfer(to)

    /**
     * Replaces the entries up to the applied position with a snapshot of the state machine.
     *
     * @param data the state of the state machine at the applied position.
     * @return the snapshot, or null when there is nothing to compact.
     * @since 1.0.0
     */
    public fun compact(data: ByteString): Snapshot? {
        val index = node.log.applied
        val entry = node.log.entryAt(index) ?: return null
        val term = entry.term.value
        node.log.compact(index)
        val snapshot = Snapshot(index = LogIndex(index), term = Term(term), membership = node.membership, data = data)
        node.snapshot = snapshot
        return snapshot
    }

    /**
     * Returns what the driver has to do now.
     *
     * @return the work.
     * @since 1.0.0
     */
    public fun ready(): Ready {
        val hardState = node.hardState()
        return Ready(
            hardState = hardState.takeIf { state -> state != node.keptHardState },
            entries = node.log.unstable(),
            snapshot = node.snapshotToApply,
            committed = node.log.toApply(),
            messages = node.outbox.toList(),
            reads = node.readStates.toList(),
            forwards = node.forwards.toList(),
        )
    }

    /**
     * Takes note that the driver carried out [ready], which must be the latest one handed out.
     *
     * @param ready the work done.
     * @since 1.0.0
     */
    public fun advance(ready: Ready) {
        ready.hardState?.let { state -> node.keptHardState = state }
        ready.entries.lastOrNull()?.let(node.log::stableTo)
        node.snapshotToApply = null
        node.outbox.clear()
        node.readStates.clear()
        node.forwards.clear()
        ready.committed.forEach { entry ->
            node.log.appliedTo(entry.index.value)
            (entry.payload as? Payload.Change)?.let { change -> applyChange(change) }
            (entry.payload as? Payload.Members)?.let { members -> node.membership = members.membership }
        }
    }

    override fun toString(): String = "RaftCore(${node.id.value}, ${node.role}, term=${node.term})"

    private fun applyChange(payload: Payload.Change) {
        node.membership = node.membership.after(payload.change)
        replication.onMembershipApplied(payload.change)
    }

    private fun observe(message: Message): Boolean {
        val term = message.term.value
        if (term > node.term) return higher(message)
        if (term < node.term) lower(message)
        return term == node.term
    }

    private fun higher(message: Message): Boolean {
        val isRequest = message is Message.PreVote || message is Message.Vote
        val isTransfer = (message as? Message.Vote)?.isTransfer == true
        if (isRequest && !isTransfer && node.isInLease) return false
        val isGrantedPreVote = message is Message.PreVoteResponse && message.isGranted
        val isPreVote = message is Message.PreVote || isGrantedPreVote
        if (!isPreVote) node.becomeFollower(message.term.value, message.from.takeIf { isFromLeader(message) })
        return true
    }

    private fun lower(message: Message) {
        val isFromLeader = message is Message.Append || message is Message.Heartbeat
        if (isFromLeader) node.send(staleAnswer(message.from))
        if (message is Message.Propose) forwarding.reject(message)
        if (message is Message.PreVote) {
            node.send(
                Message.PreVoteResponse(from = node.id, to = message.from, term = node.currentTerm, isGranted = false),
            )
        }
    }

    private fun staleAnswer(to: NodeId): Message = Message.AppendResponse(
        from = node.id,
        to = to,
        term = node.currentTerm,
        isRejected = true,
        index = LogIndex.ZERO,
        hint = LogIndex.ZERO,
    )

    private fun yieldTo(message: Message) {
        if (isFromLeader(message) && node.role != Role.Follower) node.becomeFollower(node.term, message.from)
    }

    private fun dispatch(message: Message) {
        yieldTo(message)
        when (message) {
            is Message.PreVote -> elections.onPreVote(message)
            is Message.Vote -> elections.onVote(message)
            is Message.PreVoteResponse -> elections.onResponse(message.from, message.isGranted, isPre = true)
            is Message.VoteResponse -> elections.onResponse(message.from, message.isGranted, isPre = false)
            is Message.TimeoutNow -> elections.onTimeoutNow()
            is Message.Append -> following.onAppend(message)
            is Message.Heartbeat -> following.onHeartbeat(message)
            is Message.InstallSnapshot -> following.onSnapshot(message)
            is Message.ReadIndexResponse -> following.onReadIndexResponse(message)
            is Message.AppendResponse -> replication.onAppendResponse(message)
            is Message.HeartbeatResponse -> replication.onHeartbeatResponse(message)
            is Message.ReadIndex -> reads.onReadIndex(message)
            is Message.Propose -> forwarding.onPropose(message)
            is Message.ProposeResponse -> forwarding.onProposeResponse(message)
        }
    }

    private fun isFromLeader(message: Message): Boolean =
        message is Message.Append || message is Message.Heartbeat || message is Message.InstallSnapshot
}
