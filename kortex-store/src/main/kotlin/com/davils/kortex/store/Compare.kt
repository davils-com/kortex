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

private const val NONE: String = "none"

/**
 * A condition of a [Txn] on one key, checked at the revision the transaction runs at.
 *
 * A key that does not exist has the version 0, the revisions [Revision.NONE] and no lease; a comparison of its value
 * never holds.
 *
 * @since 1.0.0
 */
public sealed interface Compare {
    /**
     * The key the condition is about.
     *
     * @since 1.0.0
     */
    public val key: Key

    /**
     * How what the store holds relates to what is named.
     *
     * @since 1.0.0
     */
    public val comparison: Comparison

    /**
     * A condition on the value, compared byte by byte.
     *
     * @property key the key the condition is about.
     * @property comparison how what the store holds relates to what is named.
     * @property value the value.
     * @since 1.0.0
     */
    public class Value(
        override val key: Key,
        override val comparison: Comparison,
        public val value: ByteString,
    ) : Compare {
        private val fields: List<Any?> get() = listOf(key, comparison, value)

        override fun equals(other: Any?): Boolean = other is Value && other.fields == fields

        override fun hashCode(): Int = fields.hashCode()

        override fun toString(): String = "Value($key, $comparison)"
    }

    /**
     * A condition on the version.
     *
     * @property key the key the condition is about.
     * @property comparison how what the store holds relates to what is named.
     * @property version the version.
     * @since 1.0.0
     */
    public class Version(
        override val key: Key,
        override val comparison: Comparison,
        public val version: Long,
    ) : Compare {
        private val fields: List<Any?> get() = listOf(key, comparison, version)

        override fun equals(other: Any?): Boolean = other is Version && other.fields == fields

        override fun hashCode(): Int = fields.hashCode()

        override fun toString(): String = "Version($key, $comparison, $version)"
    }

    /**
     * A condition on the revision that created the key.
     *
     * @property key the key the condition is about.
     * @property comparison how what the store holds relates to what is named.
     * @property revision the revision.
     * @since 1.0.0
     */
    public class CreateRevision(
        override val key: Key,
        override val comparison: Comparison,
        public val revision: Revision,
    ) : Compare {
        private val fields: List<Any?> get() = listOf(key, comparison, revision)

        override fun equals(other: Any?): Boolean = other is CreateRevision && other.fields == fields

        override fun hashCode(): Int = fields.hashCode()

        override fun toString(): String = "CreateRevision($key, $comparison, ${revision.value})"
    }

    /**
     * A condition on the revision that last wrote the key.
     *
     * @property key the key the condition is about.
     * @property comparison how what the store holds relates to what is named.
     * @property revision the revision.
     * @since 1.0.0
     */
    public class ModRevision(
        override val key: Key,
        override val comparison: Comparison,
        public val revision: Revision,
    ) : Compare {
        private val fields: List<Any?> get() = listOf(key, comparison, revision)

        override fun equals(other: Any?): Boolean = other is ModRevision && other.fields == fields

        override fun hashCode(): Int = fields.hashCode()

        override fun toString(): String = "ModRevision($key, $comparison, ${revision.value})"
    }

    /**
     * A condition on the lease of the key; null stands for none and orders before every lease.
     *
     * @property key the key the condition is about.
     * @property comparison how what the store holds relates to what is named.
     * @property lease the lease, or null.
     * @since 1.0.0
     */
    public class Lease(
        override val key: Key,
        override val comparison: Comparison,
        public val lease: LeaseId?,
    ) : Compare {
        private val fields: List<Any?> get() = listOf(key, comparison, lease)

        override fun equals(other: Any?): Boolean = other is Lease && other.fields == fields

        override fun hashCode(): Int = fields.hashCode()

        override fun toString(): String = "Lease($key, $comparison, ${lease?.value ?: NONE})"
    }
}
