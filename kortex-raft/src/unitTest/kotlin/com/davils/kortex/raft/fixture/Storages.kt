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

import com.davils.kortex.raft.HardState
import com.davils.kortex.raft.HardStateStore
import com.davils.kortex.raft.LogIndex
import com.davils.kortex.raft.Membership
import com.davils.kortex.raft.RaftStorage
import com.davils.kortex.raft.Snapshot
import com.davils.kortex.raft.SnapshotStore
import com.davils.kortex.raft.Term
import com.davils.kortex.raft.memoryStorage
import kotlinx.io.bytestring.ByteString

internal fun flakyStorage(): Pair<RaftStorage, Flaky> {
    val inner = memoryStorage()
    val flaky = Flaky(inner)
    return RaftStorage(log = flaky, hardState = inner.hardState, snapshots = inner.snapshots) to flaky
}

internal fun unreadableStorage(): RaftStorage {
    val inner = memoryStorage()
    val broken = object : HardStateStore {
        override suspend fun read(): HardState = error(GONE)

        override suspend fun write(state: HardState) = Unit
    }
    return RaftStorage(log = inner.log, hardState = broken, snapshots = inner.snapshots)
}

internal fun snapshottedStorage(members: Membership): RaftStorage {
    val inner = memoryStorage()
    val kept = Snapshot(index = LogIndex(1L), term = Term(1L), membership = members, data = ByteString(byteArrayOf(1)))
    val snapshots = object : SnapshotStore {
        override suspend fun read(): Snapshot = kept

        override suspend fun write(snapshot: Snapshot) = Unit
    }
    return RaftStorage(log = inner.log, hardState = inner.hardState, snapshots = snapshots)
}
