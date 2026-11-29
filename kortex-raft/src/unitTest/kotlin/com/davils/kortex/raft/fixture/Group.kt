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

import com.davils.kortex.fixture.raft.SplitMix
import com.davils.kortex.raft.Membership
import com.davils.kortex.raft.NodeId
import com.davils.kortex.raft.RaftBuilder
import com.davils.kortex.raft.RaftNode
import com.davils.kortex.raft.RaftStorage
import com.davils.kortex.raft.Role
import com.davils.kortex.raft.memoryStorage
import com.davils.kortex.raft.raftNode
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlin.time.Duration.Companion.milliseconds

internal class Group(private val scope: CoroutineScope, private val dispatcher: CoroutineDispatcher) {
    val nodes: MutableMap<NodeId, RaftNode> = linkedMapOf()
    val machines: MutableMap<NodeId, Recording> = linkedMapOf()
    val storages: MutableMap<NodeId, RaftStorage> = linkedMapOf()
    val cut: MutableSet<NodeId> = mutableSetOf()

    fun add(id: NodeId, members: Membership, configure: RaftBuilder.() -> Unit = {}): RaftNode {
        val machine = Recording()
        val storage = storages.getOrPut(id, ::memoryStorage)
        val node = raftNode(scope = scope, dispatcher = dispatcher, entropy = SplitMix(id.value)) {
            this.id = id
            this.members = members
            this.storage = storage
            this.machine = machine
            tick = TICK
            transport = { message ->
                if (message.from !in cut && message.to !in cut) {
                    nodes[message.to]?.receive(
                        message,
                    )
                }
            }
            configure()
        }
        nodes[id] = node
        machines[id] = machine
        return node
    }

    suspend fun leader(): RaftNode {
        repeat(MAX_POLLS) {
            val found = nodes.values.firstOrNull { node -> node.status.value.role == Role.Leader && node.id !in cut }
            if (found != null) return found
            delay(TICK)
        }
        error("No leader was elected")
    }

    suspend fun awaitApplied(id: NodeId, count: Int) {
        nodes.getValue(id).status.first { status -> status.applied.value >= count }
    }

    companion object {
        val TICK = 10.milliseconds
        private const val MAX_POLLS: Int = 1_000
    }
}
