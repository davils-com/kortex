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
 * The state of the store as a whole.
 *
 * @property revision the newest revision.
 * @property compacted the revision up to which the history was compacted, or [Revision.NONE].
 * @property usedBytes the bytes of every key and value the store keeps, its history included.
 * @property quotaBytes the most bytes it may keep.
 * @property keys how many keys exist at the newest revision.
 * @property leases how many leases are granted.
 * @property watchers how many watches are open.
 * @since 1.0.0
 */
public class StoreStatus(
    public val revision: Revision,
    public val compacted: Revision,
    public val usedBytes: Long,
    public val quotaBytes: Long,
    public val keys: Long,
    public val leases: Int,
    public val watchers: Int,
) {
    private val fields: List<Any?> get() = listOf(revision, compacted, usedBytes, quotaBytes, keys, leases, watchers)

    override fun equals(other: Any?): Boolean = other is StoreStatus && other.fields == fields

    override fun hashCode(): Int = fields.hashCode()

    override fun toString(): String = "StoreStatus(revision=${revision.value}, keys=$keys, usedBytes=$usedBytes)"
}
