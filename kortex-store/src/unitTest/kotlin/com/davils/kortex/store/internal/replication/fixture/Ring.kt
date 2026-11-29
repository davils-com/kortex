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

package com.davils.kortex.store.internal.replication.fixture

import com.davils.kore.core.outcome.failureOrNull
import com.davils.kortex.fixture.raft.SplitMix
import com.davils.kortex.raft.Membership
import com.davils.kortex.raft.NodeId
import com.davils.kortex.raft.RaftBuilder
import com.davils.kortex.raft.RaftNode
import com.davils.kortex.raft.Role
import com.davils.kortex.raft.raftNode
import com.davils.kortex.store.StoreBuilder
import com.davils.kortex.store.fixture.configurationOf
import com.davils.kortex.store.internal.replication.Replica
import com.davils.kortex.store.internal.replication.ReplicatedStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

internal class Ring(
    private val scope: CoroutineScope,
    private val dispatcher: CoroutineDispatcher,
    private val time: TimeSource.WithComparableMarks,
    size: Int = 3,
    private val snapshotEvery: Long = RaftBuilder.DEFAULT_SNAPSHOT_EVERY,
    private val configure: StoreBuilder.() -> Unit = {},
) {
    val ids: List<NodeId> = (1L..size).map(::NodeId)
    val nodes: MutableMap<NodeId, RaftNode> = linkedMapOf()
    val stores: MutableMap<NodeId, ReplicatedStore> = linkedMapOf()
    val replicas: MutableMap<NodeId, Replica> = linkedMapOf()
    val cut: MutableSet<NodeId> = mutableSetOf()

    suspend fun start(id: NodeId): ReplicatedStore {
        val replica = Replica()
        val node = raftNode(scope = scope, dispatcher = dispatcher, entropy = SplitMix(id.value)) {
            this.id = id
            members = Membership(ids.toSet())
            machine = replica
            tick = TICK
            snapshotEvery = this@Ring.snapshotEvery
            transport = { message ->
                val isCut = message.from in cut || message.to in cut
                if (!isCut) nodes[message.to]?.receive(message)
            }
        }
        val configuration = configurationOf {
            isReplicated = true
            configure()
        }
        val store = ReplicatedStore(
            configuration = configuration,
            timeSource = time,
            entropy = SplitMix(-id.value),
            node = node,
        )
        replica.bind(store)
        nodes[id] = node
        stores[id] = store
        replicas[id] = replica
        check(node.start().failureOrNull() == null) { "The member did not start" }
        return store
    }

    suspend fun startAll(): List<ReplicatedStore> = ids.map { id -> start(id) }

    suspend fun leader(): NodeId {
        repeat(MAX_POLLS) {
            val found = nodes.entries.firstOrNull { (id, node) -> node.status.value.role == Role.Leader && id !in cut }
            if (found != null) return found.key
            delay(TICK)
        }
        error("No leader was elected")
    }

    suspend fun followers(): List<NodeId> {
        val leading = leader()
        return ids.filter { id -> id != leading && id in nodes }
    }

    companion object {
        val TICK: Duration = 10.milliseconds
        private const val MAX_POLLS: Int = 1_000
    }
}
