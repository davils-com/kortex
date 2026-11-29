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
 * An entry of the log of a Raft group.
 *
 * Immutable and thread-safe.
 *
 * @property index the position, from 1.
 * @property term the term of the leader that appended it.
 * @property payload what it carries.
 * @since 1.0.0
 */
public class Entry(public val index: LogIndex, public val term: Term, public val payload: Payload) {
    /**
     * The bytes the entry counts for against the limits of a message.
     *
     * @since 1.0.0
     */
    public val size: Long get() = OVERHEAD + payload.bytes

    private val fields: List<Any?> get() = listOf(index, term, payload)

    override fun equals(other: Any?): Boolean = other is Entry && other.fields == fields

    override fun hashCode(): Int = fields.hashCode()

    override fun toString(): String = "Entry(${index.value}, ${term.value}, $payload)"

    private companion object {
        private const val OVERHEAD: Long = 32L
    }
}
