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
 * What a member must keep before it answers: its term, its vote in that term and how far it knows the log to be
 * committed.
 *
 * @property term the term.
 * @property vote the member it voted for in the term, or null.
 * @property commit the highest committed position it knows.
 * @since 1.0.0
 */
public class HardState(public val term: Term, public val vote: NodeId?, public val commit: LogIndex) {
    private val fields: List<Any?> get() = listOf(term, vote, commit)

    override fun equals(other: Any?): Boolean = other is HardState && other.fields == fields

    override fun hashCode(): Int = fields.hashCode()

    override fun toString(): String = "HardState(term=${term.value}, vote=${vote?.value ?: 0L}, commit=${commit.value})"

    /**
     * The states every member knows.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The state of a member that never took part in an election.
         *
         * @since 1.0.0
         */
        public val INITIAL: HardState = HardState(term = Term.ZERO, vote = null, commit = LogIndex.ZERO)
    }
}
