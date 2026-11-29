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

package com.davils.kortex.raft

import kotlinx.io.bytestring.ByteString

/**
 * A message between the members of a Raft group. Every message names its sender, its receiver and the term of the
 * sender; a member checks each one against its members, its term and the limits of Raft before it acts on it.
 *
 * Immutable. Its `toString` never shows a command or a snapshot.
 *
 * @since 1.0.0
 */
public sealed interface Message {
    /**
     * The sender.
     *
     * @since 1.0.0
     */
    public val from: NodeId

    /**
     * The receiver.
     *
     * @since 1.0.0
     */
    public val to: NodeId

    /**
     * The term of the sender, or the term it asks for.
     *
     * @since 1.0.0
     */
    public val term: Term

    /**
     * Asks whether the receiver would vote for the sender in the next term, without starting it, so that a member cut
     * off from the group cannot disturb it with ever higher terms.
     *
     * @property from the sender.
     * @property to the receiver.
     * @property term the term.
     * @property lastIndex the position of the last entry of the sender.
     * @property lastTerm the term of that entry.
     * @since 1.0.0
     */
    public class PreVote(
        override val from: NodeId,
        override val to: NodeId,
        override val term: Term,
        public val lastIndex: LogIndex,
        public val lastTerm: Term,
    ) : Message {
        private val fields: List<Any?> get() = listOf(from, to, term, lastIndex, lastTerm)

        override fun equals(other: Any?): Boolean = other is PreVote && other.fields == fields

        override fun hashCode(): Int = fields.hashCode()

        override fun toString(): String = "PreVote(${from.value} -> ${to.value} at ${term.value})"
    }

    /**
     * Answers a [PreVote].
     *
     * @property from the sender.
     * @property to the receiver.
     * @property term the term.
     * @property isGranted whether the receiver would vote for the sender.
     * @since 1.0.0
     */
    public class PreVoteResponse(
        override val from: NodeId,
        override val to: NodeId,
        override val term: Term,
        public val isGranted: Boolean,
    ) : Message {
        private val fields: List<Any?> get() = listOf(from, to, term, isGranted)

        override fun equals(other: Any?): Boolean = other is PreVoteResponse && other.fields == fields

        override fun hashCode(): Int = fields.hashCode()

        override fun toString(): String = "PreVoteResponse(${from.value} -> ${to.value} at ${term.value})"
    }

    /**
     * Asks for the vote of the receiver in the term of the message.
     *
     * @property from the sender.
     * @property to the receiver.
     * @property term the term.
     * @property lastIndex the position of the last entry of the sender.
     * @property lastTerm the term of that entry.
     * @property isTransfer whether the leader hands its leadership to the sender, which lets it pass the lease of the
     * leader.
     * @since 1.0.0
     */
    public class Vote(
        override val from: NodeId,
        override val to: NodeId,
        override val term: Term,
        public val lastIndex: LogIndex,
        public val lastTerm: Term,
        public val isTransfer: Boolean,
    ) : Message {
        private val fields: List<Any?> get() = listOf(from, to, term, lastIndex, lastTerm, isTransfer)

        override fun equals(other: Any?): Boolean = other is Vote && other.fields == fields

        override fun hashCode(): Int = fields.hashCode()

        override fun toString(): String = "Vote(${from.value} -> ${to.value} at ${term.value})"
    }

    /**
     * Answers a [Vote].
     *
     * @property from the sender.
     * @property to the receiver.
     * @property term the term.
     * @property isGranted whether the receiver votes for the sender.
     * @since 1.0.0
     */
    public class VoteResponse(
        override val from: NodeId,
        override val to: NodeId,
        override val term: Term,
        public val isGranted: Boolean,
    ) : Message {
        private val fields: List<Any?> get() = listOf(from, to, term, isGranted)

        override fun equals(other: Any?): Boolean = other is VoteResponse && other.fields == fields

        override fun hashCode(): Int = fields.hashCode()

        override fun toString(): String = "VoteResponse(${from.value} -> ${to.value} at ${term.value})"
    }

    /**
     * Replicates entries of the leader after a position the receiver should hold.
     *
     * @property from the sender.
     * @property to the receiver.
     * @property term the term.
     * @property prevIndex the position before the entries.
     * @property prevTerm the term of the entry at that position.
     * @property entries the entries, at most [Limits.MAX_APPEND_ENTRIES].
     * @property commit the highest committed position of the leader.
     * @since 1.0.0
     */
    public class Append(
        override val from: NodeId,
        override val to: NodeId,
        override val term: Term,
        public val prevIndex: LogIndex,
        public val prevTerm: Term,
        public val entries: List<Entry>,
        public val commit: LogIndex,
    ) : Message {
        private val fields: List<Any?> get() = listOf(from, to, term, prevIndex, prevTerm, entries, commit)

        override fun equals(other: Any?): Boolean = other is Append && other.fields == fields

        override fun hashCode(): Int = fields.hashCode()

        override fun toString(): String = "Append(${from.value} -> ${to.value} at ${term.value})"
    }

    /**
     * Answers an [Append] or an [InstallSnapshot].
     *
     * @property from the sender.
     * @property to the receiver.
     * @property term the term.
     * @property isRejected whether the receiver did not hold the entry before the entries.
     * @property index the last position it now holds, or the position it rejected.
     * @property hint the last position of its log when it rejected.
     * @since 1.0.0
     */
    public class AppendResponse(
        override val from: NodeId,
        override val to: NodeId,
        override val term: Term,
        public val isRejected: Boolean,
        public val index: LogIndex,
        public val hint: LogIndex,
    ) : Message {
        private val fields: List<Any?> get() = listOf(from, to, term, isRejected, index, hint)

        override fun equals(other: Any?): Boolean = other is AppendResponse && other.fields == fields

        override fun hashCode(): Int = fields.hashCode()

        override fun toString(): String = "AppendResponse(${from.value} -> ${to.value} at ${term.value})"
    }

    /**
     * Tells the receiver that the sender still leads, and how far the log is committed.
     *
     * @property from the sender.
     * @property to the receiver.
     * @property term the term.
     * @property commit the committed position the receiver may take over.
     * @property context the read the heartbeat confirms, or null.
     * @since 1.0.0
     */
    public class Heartbeat(
        override val from: NodeId,
        override val to: NodeId,
        override val term: Term,
        public val commit: LogIndex,
        public val context: ByteString?,
    ) : Message {
        private val fields: List<Any?> get() = listOf(from, to, term, commit, context)

        override fun equals(other: Any?): Boolean = other is Heartbeat && other.fields == fields

        override fun hashCode(): Int = fields.hashCode()

        override fun toString(): String = "Heartbeat(${from.value} -> ${to.value} at ${term.value})"
    }

    /**
     * Answers a [Heartbeat].
     *
     * @property from the sender.
     * @property to the receiver.
     * @property term the term.
     * @property context the read of the heartbeat, or null.
     * @since 1.0.0
     */
    public class HeartbeatResponse(
        override val from: NodeId,
        override val to: NodeId,
        override val term: Term,
        public val context: ByteString?,
    ) : Message {
        private val fields: List<Any?> get() = listOf(from, to, term, context)

        override fun equals(other: Any?): Boolean = other is HeartbeatResponse && other.fields == fields

        override fun hashCode(): Int = fields.hashCode()

        override fun toString(): String = "HeartbeatResponse(${from.value} -> ${to.value} at ${term.value})"
    }

    /**
     * Replaces the log of the receiver with a snapshot, for a member that lags behind the compaction of the leader.
     *
     * @property from the sender.
     * @property to the receiver.
     * @property term the term.
     * @property snapshot the snapshot.
     * @since 1.0.0
     */
    public class InstallSnapshot(
        override val from: NodeId,
        override val to: NodeId,
        override val term: Term,
        public val snapshot: Snapshot,
    ) : Message {
        private val fields: List<Any?> get() = listOf(from, to, term, snapshot)

        override fun equals(other: Any?): Boolean = other is InstallSnapshot && other.fields == fields

        override fun hashCode(): Int = fields.hashCode()

        override fun toString(): String = "InstallSnapshot(${from.value} -> ${to.value} at ${term.value})"
    }

    /**
     * Tells the receiver to start an election at once, when the leader hands its leadership to it.
     *
     * @property from the sender.
     * @property to the receiver.
     * @property term the term.
     * @since 1.0.0
     */
    public class TimeoutNow(
        override val from: NodeId,
        override val to: NodeId,
        override val term: Term,
    ) : Message {
        private val fields: List<Any?> get() = listOf(from, to, term)

        override fun equals(other: Any?): Boolean = other is TimeoutNow && other.fields == fields

        override fun hashCode(): Int = fields.hashCode()

        override fun toString(): String = "TimeoutNow(${from.value} -> ${to.value} at ${term.value})"
    }

    /**
     * Asks the leader for the position up to which a read must wait to see every committed write.
     *
     * @property from the sender.
     * @property to the receiver.
     * @property term the term.
     * @property context the read, at most [Limits.MAX_CONTEXT_BYTES].
     * @since 1.0.0
     */
    public class ReadIndex(
        override val from: NodeId,
        override val to: NodeId,
        override val term: Term,
        public val context: ByteString,
    ) : Message {
        private val fields: List<Any?> get() = listOf(from, to, term, context)

        override fun equals(other: Any?): Boolean = other is ReadIndex && other.fields == fields

        override fun hashCode(): Int = fields.hashCode()

        override fun toString(): String = "ReadIndex(${from.value} -> ${to.value} at ${term.value})"
    }

    /**
     * Answers a [ReadIndex] once a majority confirmed the leadership.
     *
     * @property from the sender.
     * @property to the receiver.
     * @property term the term.
     * @property context the read.
     * @property index the position the read waits for.
     * @since 1.0.0
     */
    public class ReadIndexResponse(
        override val from: NodeId,
        override val to: NodeId,
        override val term: Term,
        public val context: ByteString,
        public val index: LogIndex,
    ) : Message {
        private val fields: List<Any?> get() = listOf(from, to, term, context, index)

        override fun equals(other: Any?): Boolean = other is ReadIndexResponse && other.fields == fields

        override fun hashCode(): Int = fields.hashCode()

        override fun toString(): String = "ReadIndexResponse(${from.value} -> ${to.value} at ${term.value})"
    }

    /**
     * Hands a command a follower was asked for to the leader, which appends it and answers with a [ProposeResponse].
     *
     * @property from the sender.
     * @property to the receiver.
     * @property term the term.
     * @property context the proposal, at most [Limits.MAX_CONTEXT_BYTES].
     * @property command the command, at most [Limits.MAX_ENTRY_BYTES].
     * @since 1.0.0
     */
    public class Propose(
        override val from: NodeId,
        override val to: NodeId,
        override val term: Term,
        public val context: ByteString,
        public val command: ByteString,
    ) : Message {
        private val fields: List<Any?> get() = listOf(from, to, term, context, command)

        override fun equals(other: Any?): Boolean = other is Propose && other.fields == fields

        override fun hashCode(): Int = fields.hashCode()

        override fun toString(): String = "Propose(${from.value} -> ${to.value} at ${term.value})"
    }

    /**
     * Answers a [Propose] with the position the leader appended the command at, or refuses it.
     *
     * @property from the sender.
     * @property to the receiver.
     * @property term the term, which is the term of the appended entry.
     * @property context the proposal.
     * @property index the position of the entry; zero when it was refused.
     * @property isRejected whether the leader refused the command, which then never takes effect.
     * @since 1.0.0
     */
    public class ProposeResponse(
        override val from: NodeId,
        override val to: NodeId,
        override val term: Term,
        public val context: ByteString,
        public val index: LogIndex,
        public val isRejected: Boolean,
    ) : Message {
        private val fields: List<Any?> get() = listOf(from, to, term, context, index, isRejected)

        override fun equals(other: Any?): Boolean = other is ProposeResponse && other.fields == fields

        override fun hashCode(): Int = fields.hashCode()

        override fun toString(): String = "ProposeResponse(${from.value} -> ${to.value} at ${term.value})"
    }
}
