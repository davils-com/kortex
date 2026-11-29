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

import kotlinx.io.bytestring.ByteString

/**
 * The state of the state machine at a position of the log, which replaces every entry up to it.
 *
 * @property index the position of the last entry it contains.
 * @property term the term of that entry.
 * @property membership the members at that position.
 * @property data the state of the state machine, at most [Limits.MAX_SNAPSHOT_BYTES]; never shown.
 * @since 1.0.0
 */
public class Snapshot(
    public val index: LogIndex,
    public val term: Term,
    public val membership: Membership,
    public val data: ByteString,
) {
    private val fields: List<Any?> get() = listOf(index, term, membership, data)

    override fun equals(other: Any?): Boolean = other is Snapshot && other.fields == fields

    override fun hashCode(): Int = fields.hashCode()

    override fun toString(): String = "Snapshot(${index.value}, ${term.value}, ${data.size} bytes)"
}
