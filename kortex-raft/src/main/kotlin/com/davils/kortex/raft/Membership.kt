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
 * The members of a Raft group: the voters, whose majority decides, and the learners, which only replicate.
 *
 * Immutable and thread-safe.
 *
 * @param voters the voters.
 * @param learners the learners, none of them a voter.
 * @throws IllegalArgumentException when a member is both, or there are more than [Limits.MAX_MEMBERS].
 * @since 1.0.0
 */
public class Membership(voters: Set<NodeId>, learners: Set<NodeId> = emptySet()) {
    /**
     * The voters.
     *
     * @since 1.0.0
     */
    public val voters: Set<NodeId> = voters.toSet()

    /**
     * The learners.
     *
     * @since 1.0.0
     */
    public val learners: Set<NodeId> = learners.toSet()

    /**
     * Every member, the voters first.
     *
     * @since 1.0.0
     */
    public val members: Set<NodeId> get() = voters + learners

    /**
     * How many voters make a majority.
     *
     * @since 1.0.0
     */
    public val quorum: Int get() = voters.size / 2 + 1

    init {
        require(voters.none { voter -> voter in learners }) { "A member is a voter or a learner" }
        require(
            voters.size + learners.size <= Limits.MAX_MEMBERS,
        ) { "A group has at most ${Limits.MAX_MEMBERS} members" }
    }

    /**
     * Returns whether [change] can be applied: a learner that joins is no member yet, a promoted member is a
     * learner, a removed member is a member, the last voter stays and the group stays within its limits.
     *
     * @param change the change.
     * @return whether it can be applied.
     * @since 1.0.0
     */
    public fun accepts(change: MembershipChange): Boolean = when (change) {
        is MembershipChange.AddLearner -> change.node !in members && members.size < Limits.MAX_MEMBERS
        is MembershipChange.Promote -> change.node in learners
        is MembershipChange.Remove -> change.node in learners || isRemovableVoter(change.node)
    }

    private fun isRemovableVoter(node: NodeId): Boolean = node in voters && voters.size > 1

    /**
     * Returns the members after [change], or these members when it cannot be applied.
     *
     * @param change the change.
     * @return the members afterwards.
     * @since 1.0.0
     */
    public fun after(change: MembershipChange): Membership {
        if (!accepts(change)) return this
        return when (change) {
            is MembershipChange.AddLearner -> Membership(voters = voters, learners = learners + change.node)
            is MembershipChange.Promote -> Membership(voters = voters + change.node, learners = learners - change.node)
            is MembershipChange.Remove -> Membership(voters = voters - change.node, learners = learners - change.node)
        }
    }

    override fun equals(other: Any?): Boolean =
        other is Membership && other.voters == voters && other.learners == learners

    override fun hashCode(): Int = listOf(voters, learners).hashCode()

    override fun toString(): String = "Membership(voters=${voters.map(
        NodeId::value,
    )}, learners=${learners.map(NodeId::value)})"

    /**
     * The members every group knows.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * No members: the membership of a node that joins and learns its group from the leader.
         *
         * @since 1.0.0
         */
        public val EMPTY: Membership = Membership(emptySet())
    }
}
