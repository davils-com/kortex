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

package com.davils.kortex.store.fixture

import com.davils.kortex.client.Clients
import com.davils.kortex.raft.Membership
import com.davils.kortex.raft.NodeId
import com.davils.kortex.raft.Raft
import com.davils.kortex.raft.Role
import com.davils.kortex.server.Server
import com.davils.kortex.store.Store
import com.davils.kortex.testing.withTestService
import kotlinx.coroutines.delay
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

private const val MAX_POLLS: Int = 1_500

private val tick: Duration = 20.milliseconds

internal class Replicated(private val mesh: Mesh, private val names: List<String>) {
    suspend fun <R> withMembers(block: suspend (List<Member>) -> R): R = joined(
        started = names,
        joined = emptyList(),
        block = block,
    )

    suspend fun leaderOf(members: List<Member>): Member {
        repeat(MAX_POLLS) {
            val found = members.firstOrNull { member -> member.node.status.value.role == Role.Leader }
            if (found != null) return found
            delay(tick)
        }
        error("No leader was elected")
    }

    private suspend fun <R> joined(started: List<String>, joined: List<Member>, block: suspend (List<Member>) -> R): R {
        val next = started.firstOrNull() ?: return block(joined)
        val rest = started.drop(1)
        return withMember(next) { member -> joined(started = rest, joined = joined + member, block = block) }
    }

    private suspend fun <R> withMember(name: String, block: suspend (Member) -> R): R {
        val membership = Membership(names.map(::idOf).toSet())
        return withTestService(name = name, configure = {
            install(Server) { with(mesh) { listen(name) } }
            install(Clients) { with(mesh) { reach(name) } }
            install(Raft) {
                node {
                    id = idOf(name)
                    members = membership
                    tick = com.davils.kortex.store.fixture.tick
                }
                names.filter { peer -> peer != name }.forEach { peer ->
                    peer(
                        idOf(peer),
                        principal = mesh.principalOf(peer),
                        via = peer,
                    )
                }
            }
            install(Store) { isReplicated = true }
        }) { tested ->
            mesh.started(name, tested)
            val member = Member(
                name = name,
                id = idOf(name),
                service = tested,
                node = checkNotNull(tested.plugin(Raft)),
                store = checkNotNull(tested.plugin(Store)),
            )
            block(member)
        }
    }

    private fun idOf(name: String): NodeId = NodeId(names.indexOf(name) + 1L)
}
