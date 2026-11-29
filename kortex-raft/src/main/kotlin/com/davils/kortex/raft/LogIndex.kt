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
 * The position of an entry in the log of a Raft group, starting at 1; 0 stands for the empty log.
 *
 * @property value the number, never negative.
 * @throws IllegalArgumentException when [value] must not be negative.
 * @since 1.0.0
 */
@JvmInline
public value class LogIndex(public val value: Long) : Comparable<LogIndex> {
    init {
        require(value >= 0L) { "LogIndex must not be negative, but was $value" }
    }

    override fun compareTo(other: LogIndex): Int = value.compareTo(other.value)

    override fun toString(): String = "LogIndex($value)"

    /**
     * The positions every log knows.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The position before the first entry.
         *
         * @since 1.0.0
         */
        public val ZERO: LogIndex = LogIndex(0L)
    }
}
