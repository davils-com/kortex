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

package com.davils.kortex.store

import kotlinx.io.bytestring.ByteString

/**
 * What a call or a branch of a [Txn] does.
 *
 * @since 1.0.0
 */
public sealed interface Operation {
    /**
     * Reads the keys of a range in their order.
     *
     * @property range the keys.
     * @property limit the most key-value pairs to return, between 1 and [Limits.MAX_RANGE_LIMIT].
     * @property revision the revision to read at, or null for the newest.
     * @property isKeysOnly whether the values are left out.
     * @property isCountOnly whether only the number of keys is returned.
     * @throws IllegalArgumentException when [limit] is out of its range.
     * @since 1.0.0
     */
    public class Range(
        public val range: KeyRange,
        public val limit: Int = Limits.DEFAULT_RANGE_LIMIT,
        public val revision: Revision? = null,
        public val isKeysOnly: Boolean = false,
        public val isCountOnly: Boolean = false,
    ) : Operation {
        init {
            require(limit in 1..Limits.MAX_RANGE_LIMIT) { "A range returns between 1 and ${Limits.MAX_RANGE_LIMIT}" }
        }

        private val fields: List<Any?> get() = listOf(range, limit, revision, isKeysOnly, isCountOnly)

        override fun equals(other: Any?): Boolean = other is Range && other.fields == fields

        override fun hashCode(): Int = fields.hashCode()

        override fun toString(): String = "Range($range, limit=$limit)"
    }

    /**
     * Writes a value under a key.
     *
     * @property key the key.
     * @property value the value, at most [Limits.MAX_VALUE_BYTES] bytes.
     * @property lease the lease the key is bound to, or null; the key is deleted when the lease ends.
     * @property isPreviousReturned whether the key-value pair it replaces is returned.
     * @throws IllegalArgumentException when [value] is too large.
     * @since 1.0.0
     */
    public class Put(
        public val key: Key,
        public val value: ByteString,
        public val lease: LeaseId? = null,
        public val isPreviousReturned: Boolean = false,
    ) : Operation {
        init {
            require(value.size <= Limits.MAX_VALUE_BYTES) { "A value has at most ${Limits.MAX_VALUE_BYTES} bytes" }
        }

        private val fields: List<Any?> get() = listOf(key, value, lease, isPreviousReturned)

        override fun equals(other: Any?): Boolean = other is Put && other.fields == fields

        override fun hashCode(): Int = fields.hashCode()

        override fun toString(): String = "Put($key, ${value.size} bytes)"
    }

    /**
     * Deletes the keys of a range.
     *
     * @property range the keys.
     * @property isPreviousReturned whether the deleted key-value pairs are returned.
     * @since 1.0.0
     */
    public class Delete(public val range: KeyRange, public val isPreviousReturned: Boolean = false) : Operation {
        private val fields: List<Any?> get() = listOf(range, isPreviousReturned)

        override fun equals(other: Any?): Boolean = other is Delete && other.fields == fields

        override fun hashCode(): Int = fields.hashCode()

        override fun toString(): String = "Delete($range)"
    }
}
