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
 * A term of a Raft group: a period with at most one leader.
 *
 * @property value the number, never negative.
 * @throws IllegalArgumentException when [value] must not be negative.
 * @since 1.0.0
 */
@JvmInline
public value class Term(public val value: Long) : Comparable<Term> {
    init {
        require(value >= 0L) { "Term must not be negative, but was $value" }
    }

    override fun compareTo(other: Term): Int = value.compareTo(other.value)

    override fun toString(): String = "Term($value)"

    /**
     * The terms every group knows.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The term before the first election.
         *
         * @since 1.0.0
         */
        public val ZERO: Term = Term(0L)
    }
}
