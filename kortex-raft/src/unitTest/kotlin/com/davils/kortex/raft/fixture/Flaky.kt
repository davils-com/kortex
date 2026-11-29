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

package com.davils.kortex.raft.fixture

import com.davils.kortex.raft.Entry
import com.davils.kortex.raft.LogIndex
import com.davils.kortex.raft.LogStore
import com.davils.kortex.raft.RaftStorage

internal const val GONE: String = "The disk is gone"

internal class Flaky(private val inner: RaftStorage) : LogStore {
    var isBroken: Boolean = false

    var isCompactBroken: Boolean = false

    override suspend fun read(): List<Entry> = inner.log.read()

    override suspend fun write(entries: List<Entry>) {
        check(!isBroken) { GONE }
        inner.log.write(entries)
    }

    override suspend fun compact(through: LogIndex) {
        check(!isBroken && !isCompactBroken) { GONE }
        inner.log.compact(through)
    }
}
