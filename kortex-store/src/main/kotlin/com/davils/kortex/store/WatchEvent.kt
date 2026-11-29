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
 * What a watch sees: every change of its range in the order of the revisions, or why it ended.
 *
 * @since 1.0.0
 */
public sealed interface WatchEvent {
    /**
     * A key was written.
     *
     * @property value the key-value pair as written.
     * @property previous what it replaced, when the watch asked for it and there was one.
     * @since 1.0.0
     */
    public class Put(public val value: KeyValue, public val previous: KeyValue?) : WatchEvent {
        private val fields: List<Any?> get() = listOf(value, previous)

        override fun equals(other: Any?): Boolean = other is Put && other.fields == fields

        override fun hashCode(): Int = fields.hashCode()

        override fun toString(): String = "Put($value)"
    }

    /**
     * A key was deleted.
     *
     * @property key the key.
     * @property revision the revision that deleted it.
     * @property previous what was deleted, when the watch asked for it.
     * @since 1.0.0
     */
    public class Delete(
        public val key: Key,
        public val revision: Revision,
        public val previous: KeyValue?,
    ) : WatchEvent {
        private val fields: List<Any?> get() = listOf(key, revision, previous)

        override fun equals(other: Any?): Boolean = other is Delete && other.fields == fields

        override fun hashCode(): Int = fields.hashCode()

        override fun toString(): String = "Delete($key, ${revision.value})"
    }

    /**
     * The watch ended; the flow completes after this event.
     *
     * @property failure why it ended.
     * @since 1.0.0
     */
    public class Cancelled(public val failure: StoreFailure) : WatchEvent {
        override fun equals(other: Any?): Boolean = other is Cancelled && other.failure == failure

        override fun hashCode(): Int = failure.hashCode()

        override fun toString(): String = "Cancelled($failure)"
    }
}
