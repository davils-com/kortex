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

/**
 * Why a node refused or could not finish a call.
 *
 * @since 1.0.0
 */
public sealed interface RaftFailure {
    /**
     * Only the leader takes it.
     *
     * @property leader the leader as far as the node knows, or null.
     * @since 1.0.0
     */
    public class NotLeader(public val leader: NodeId?) : RaftFailure {
        override fun equals(other: Any?): Boolean = other is NotLeader && other.leader == leader

        override fun hashCode(): Int = leader.hashCode()

        override fun toString(): String = "NotLeader(${leader?.value ?: 0L})"
    }

    /**
     * The leader hands its leadership over.
     *
     * @since 1.0.0
     */
    public object TransferInProgress : RaftFailure {
        override fun toString(): String = "TransferInProgress"
    }

    /**
     * A change of the members is not applied yet.
     *
     * @since 1.0.0
     */
    public object ChangePending : RaftFailure {
        override fun toString(): String = "ChangePending"
    }

    /**
     * The change or the transfer does not fit the members.
     *
     * @since 1.0.0
     */
    public object InvalidChange : RaftFailure {
        override fun toString(): String = "InvalidChange"
    }

    /**
     * The command is larger than [Limits.MAX_ENTRY_BYTES].
     *
     * @since 1.0.0
     */
    public object TooLarge : RaftFailure {
        override fun toString(): String = "TooLarge"
    }

    /**
     * The entry or the read was lost before it took effect, so it never will.
     *
     * @since 1.0.0
     */
    public object Dropped : RaftFailure {
        override fun toString(): String = "Dropped"
    }

    /**
     * The entry may or may not have taken effect: the node learned the state from a snapshot.
     *
     * @since 1.0.0
     */
    public object Indeterminate : RaftFailure {
        override fun toString(): String = "Indeterminate"
    }

    /**
     * The node is not running.
     *
     * @since 1.0.0
     */
    public object Stopped : RaftFailure {
        override fun toString(): String = "Stopped"
    }

    /**
     * The storage or the state machine failed, which stopped the node.
     *
     * @property cause the kind of failure, never its message.
     * @since 1.0.0
     */
    public class Failed(public val cause: String) : RaftFailure {
        override fun equals(other: Any?): Boolean = other is Failed && other.cause == cause

        override fun hashCode(): Int = cause.hashCode()

        override fun toString(): String = "Failed($cause)"
    }
}
