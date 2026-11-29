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
 * A revision of the store: the number of the write that made a state, starting at 1 for the empty store and growing
 * by one with every transaction that writes.
 *
 * @property value the number, never negative; 0 stands for a key that does not exist.
 * @throws IllegalArgumentException when [value] is negative.
 * @since 1.0.0
 */
@JvmInline
public value class Revision(public val value: Long) : Comparable<Revision> {
    init {
        require(value >= 0L) { "A revision is never negative, but was $value" }
    }

    override fun compareTo(other: Revision): Int = value.compareTo(other.value)

    override fun toString(): String = "Revision($value)"

    /**
     * The revisions every store knows.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The revision of a key that does not exist.
         *
         * @since 1.0.0
         */
        public val NONE: Revision = Revision(0L)

        /**
         * The revision of the empty store.
         *
         * @since 1.0.0
         */
        public val FIRST: Revision = Revision(1L)
    }
}
