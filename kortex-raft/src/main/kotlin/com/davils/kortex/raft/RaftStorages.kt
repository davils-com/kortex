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

import com.davils.kortex.raft.internal.MemoryHardState
import com.davils.kortex.raft.internal.MemorySnapshots
import com.davils.kortex.raft.internal.MemoryStore

/**
 * Returns storage in memory: it lives as long as the process, so a member that restarts with a new one must join under
 * a new identity.
 *
 * @return the storage.
 * @since 1.0.0
 */
public fun memoryStorage(): RaftStorage {
    val store = MemoryStore()
    return RaftStorage(log = store, hardState = MemoryHardState(store), snapshots = MemorySnapshots(store))
}
