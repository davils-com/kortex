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
 * The state of a node as it was last seen.
 *
 * @property role the role, or null while the node is not running.
 * @property term the term.
 * @property leader the leader as far as the node knows, or null.
 * @property commit the highest committed position it knows.
 * @property applied the highest position its state machine applied.
 * @property membership the members as applied.
 * @property failure why the node stopped by itself, or null.
 * @since 1.0.0
 */
public class RaftStatus(
    public val role: Role?,
    public val term: Term,
    public val leader: NodeId?,
    public val commit: LogIndex,
    public val applied: LogIndex,
    public val membership: Membership,
    public val failure: RaftFailure?,
) {
    private val fields: List<Any?> get() = listOf(role, term, leader, commit, applied, membership, failure)

    override fun equals(other: Any?): Boolean = other is RaftStatus && other.fields == fields

    override fun hashCode(): Int = fields.hashCode()

    override fun toString(): String =
        "RaftStatus(${role?.name ?: STOPPED_NAME}, term=${term.value}, applied=${applied.value})"

    /**
     * The status every node starts with.
     *
     * @since 1.0.0
     */
    public companion object {
        private const val STOPPED_NAME: String = "stopped"

        /**
         * Not running yet.
         *
         * @since 1.0.0
         */
        public val STOPPED: RaftStatus = RaftStatus(
            role = null,
            term = Term.ZERO,
            leader = null,
            commit = LogIndex.ZERO,
            applied = LogIndex.ZERO,
            membership = Membership.EMPTY,
            failure = null,
        )
    }
}
