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
 * The keys an operation, a comparison or a watch covers, ordered byte by byte.
 *
 * @since 1.0.0
 */
public sealed interface KeyRange {
    /**
     * One key.
     *
     * @property key the key.
     * @since 1.0.0
     */
    public class Single(public val key: Key) : KeyRange {
        override fun equals(other: Any?): Boolean = other is Single && other.key == key

        override fun hashCode(): Int = key.hashCode()

        override fun toString(): String = "Single($key)"
    }

    /**
     * Every key that starts with a prefix, the prefix itself included.
     *
     * @property prefix the prefix.
     * @since 1.0.0
     */
    public class Prefix(public val prefix: Key) : KeyRange {
        override fun equals(other: Any?): Boolean = other is Prefix && other.prefix == prefix

        override fun hashCode(): Int = prefix.hashCode()

        override fun toString(): String = "Prefix($prefix)"
    }

    /**
     * Every key from a start, included, up to an end, excluded.
     *
     * @property start the first key.
     * @property end the first key after the range.
     * @throws IllegalArgumentException when [end] does not come after [start].
     * @since 1.0.0
     */
    public class Between(public val start: Key, public val end: Key) : KeyRange {
        init {
            require(start < end) { "A range ends after it starts" }
        }

        private val fields: List<Any?> get() = listOf(start, end)

        override fun equals(other: Any?): Boolean = other is Between && other.fields == fields

        override fun hashCode(): Int = fields.hashCode()

        override fun toString(): String = "Between($start, $end)"
    }

    /**
     * Every key from a start on, the start included.
     *
     * @property start the first key.
     * @since 1.0.0
     */
    public class From(public val start: Key) : KeyRange {
        override fun equals(other: Any?): Boolean = other is From && other.start == start

        override fun hashCode(): Int = start.hashCode()

        override fun toString(): String = "From($start)"
    }

    /**
     * Every key.
     *
     * @since 1.0.0
     */
    public object All : KeyRange {
        override fun toString(): String = "All"
    }
}
