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

@file:OptIn(DavilsInternal::class)

package com.davils.kortex.fixture.raft

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.raft.Entry
import com.davils.kortex.raft.HardState
import com.davils.kortex.raft.Membership
import com.davils.kortex.raft.NodeId
import com.davils.kortex.raft.Snapshot
import com.davils.kortex.raft.core.CoreSettings
import com.davils.kortex.raft.core.RaftCore
import com.davils.kortex.raft.core.Ready
import com.davils.kortex.raft.core.Restored

public class SimNode(
    public val id: NodeId,
    private val settings: CoreSettings,
    private val seed: Long,
    private val initial: Membership,
) {
    private val kept: MutableList<Entry> = mutableListOf()
    private var keptHardState: HardState = HardState.INITIAL
    private var keptSnapshot: Snapshot? = null
    private var restarts: Long = 0L

    public var core: RaftCore = coreOf(Restored.EMPTY)
        private set

    public var machine: KvMachine = KvMachine()
        private set

    public var isUp: Boolean = true
        private set

    public fun crash() {
        isUp = false
    }

    public fun restart() {
        restarts += 1
        val restored = Restored(hardState = keptHardState, snapshot = keptSnapshot, entries = kept.toList())
        core = coreOf(restored)
        machine = KvMachine()
        keptSnapshot?.let { snapshot -> machine.restore(snapshot.data) }
        isUp = true
    }

    public fun keep(ready: Ready) {
        ready.hardState?.let { state -> keptHardState = state }
        ready.snapshot?.let(::keepSnapshot)
        val first = ready.entries.firstOrNull()?.index ?: return
        kept.removeAll { entry -> entry.index >= first }
        kept += ready.entries
    }

    public fun compacted(snapshot: Snapshot) {
        keepSnapshot(snapshot)
    }

    private fun keepSnapshot(snapshot: Snapshot) {
        keptSnapshot = snapshot
        kept.removeAll { entry -> entry.index <= snapshot.index }
    }

    private fun coreOf(restored: Restored): RaftCore = RaftCore(
        id = id,
        settings = settings,
        entropy = SplitMix(seed + restarts),
        restored = restored,
        initial = initial,
    )
}
