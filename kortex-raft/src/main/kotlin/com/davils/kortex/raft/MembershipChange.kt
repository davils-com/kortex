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
 * A change of the members of a Raft group, made one member at a time: a new member joins as a learner, which
 * replicates but does not vote, until it is promoted.
 *
 * @since 1.0.0
 */
public sealed interface MembershipChange {
    /**
     * The member the change is about.
     *
     * @since 1.0.0
     */
    public val node: NodeId

    /**
     * Adds a learner.
     *
     * @property node the new member.
     * @since 1.0.0
     */
    public class AddLearner(override val node: NodeId) : MembershipChange {
        override fun equals(other: Any?): Boolean = other is AddLearner && other.node == node

        override fun hashCode(): Int = node.hashCode()

        override fun toString(): String = "AddLearner(${node.value})"
    }

    /**
     * Makes a learner a voter.
     *
     * @property node the learner.
     * @since 1.0.0
     */
    public class Promote(override val node: NodeId) : MembershipChange {
        override fun equals(other: Any?): Boolean = other is Promote && other.node == node

        override fun hashCode(): Int = node.hashCode()

        override fun toString(): String = "Promote(${node.value})"
    }

    /**
     * Removes a voter or a learner.
     *
     * @property node the member.
     * @since 1.0.0
     */
    public class Remove(override val node: NodeId) : MembershipChange {
        override fun equals(other: Any?): Boolean = other is Remove && other.node == node

        override fun hashCode(): Int = node.hashCode()

        override fun toString(): String = "Remove(${node.value})"
    }
}
