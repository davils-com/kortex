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

/**
 * What an [Operation] found or did.
 *
 * @since 1.0.0
 */
public sealed interface OperationResult {
    /**
     * The revision of the store after the operation.
     *
     * @since 1.0.0
     */
    public val revision: Revision

    /**
     * What a [Operation.Range] found.
     *
     * @property revision the revision of the store after the operation.
     * @property values the key-value pairs in the order of their keys; empty when only the number was asked for.
     * @property count how many keys the range holds, beyond the limit too.
     * @property isMore whether the range holds more key-value pairs than were returned.
     * @since 1.0.0
     */
    public class Range(
        override val revision: Revision,
        public val values: List<KeyValue>,
        public val count: Long,
        public val isMore: Boolean,
    ) : OperationResult {
        private val fields: List<Any?> get() = listOf(revision, values, count, isMore)

        override fun equals(other: Any?): Boolean = other is Range && other.fields == fields

        override fun hashCode(): Int = fields.hashCode()

        override fun toString(): String = "Range(${revision.value}, ${values.size} of $count)"
    }

    /**
     * What a [Operation.Put] did.
     *
     * @property revision the revision of the store after the operation.
     * @property previous the key-value pair it replaced, when it was asked for and there was one.
     * @since 1.0.0
     */
    public class Put(override val revision: Revision, public val previous: KeyValue?) : OperationResult {
        private val fields: List<Any?> get() = listOf(revision, previous)

        override fun equals(other: Any?): Boolean = other is Put && other.fields == fields

        override fun hashCode(): Int = fields.hashCode()

        override fun toString(): String = "Put(${revision.value})"
    }

    /**
     * What a [Operation.Delete] did.
     *
     * @property revision the revision of the store after the operation.
     * @property deleted how many keys it deleted.
     * @property previous the deleted key-value pairs, when they were asked for.
     * @since 1.0.0
     */
    public class Delete(
        override val revision: Revision,
        public val deleted: Long,
        public val previous: List<KeyValue>,
    ) : OperationResult {
        private val fields: List<Any?> get() = listOf(revision, deleted, previous)

        override fun equals(other: Any?): Boolean = other is Delete && other.fields == fields

        override fun hashCode(): Int = fields.hashCode()

        override fun toString(): String = "Delete(${revision.value}, $deleted)"
    }
}
