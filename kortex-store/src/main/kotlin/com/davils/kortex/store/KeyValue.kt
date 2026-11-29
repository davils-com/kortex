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
 * A key with its value as the store keeps it.
 *
 * Immutable. Its `toString` shows neither the key nor the value.
 *
 * @property key the key.
 * @property value the value; empty when a range asked for the keys only.
 * @property createRevision the revision that created the key since it last did not exist.
 * @property modRevision the revision that last wrote the key.
 * @property version how often the key was written since it was created, starting at 1.
 * @property lease the lease the key is bound to, or null.
 * @since 1.0.0
 */
public class KeyValue(
    public val key: Key,
    public val value: ByteString,
    public val createRevision: Revision,
    public val modRevision: Revision,
    public val version: Long,
    public val lease: LeaseId?,
) {
    private val fields: List<Any?> get() = listOf(key, value, createRevision, modRevision, version, lease)

    override fun equals(other: Any?): Boolean = other is KeyValue && other.fields == fields

    override fun hashCode(): Int = fields.hashCode()

    override fun toString(): String = "KeyValue($key, modRevision=${modRevision.value}, version=$version)"
}
