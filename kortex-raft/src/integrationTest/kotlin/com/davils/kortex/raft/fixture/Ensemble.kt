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

import com.davils.kortex.client.Clients
import com.davils.kortex.raft.Membership
import com.davils.kortex.raft.NodeId
import com.davils.kortex.raft.Raft
import com.davils.kortex.raft.RaftBuilder
import com.davils.kortex.raft.Role
import com.davils.kortex.server.Server
import com.davils.kortex.testing.withTestService
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

internal class Ensemble(
    private val wiring: Wiring,
    private val members: List<String>,
    private val snapshotEvery: Long = RaftBuilder.DEFAULT_SNAPSHOT_EVERY,
) {
    suspend fun <R> withMember(name: String, block: suspend (Member) -> R): R {
        val machine = Kv()
        val membership = Membership(members.map(::idOf).toSet())
        return withTestService(name = name, configure = {
            install(Server) { with(wiring) { listen(name) } }
            install(Clients) { with(wiring) { reach(name) } }
            install(Raft) {
                node {
                    id = idOf(name)
                    members = membership
                    this.machine = machine
                    tick = TICK
                    snapshotEvery = this@Ensemble.snapshotEvery
                }
                peersOf(
                    name,
                ).forEach { peer ->
                    peer(
                        idOf(peer),
                        principal = wiring.principalOf(name = name, peer = peer),
                        via = peer,
                    )
                }
            }
        }) { tested ->
            wiring.started(name, tested)
            block(Member(name = name, node = checkNotNull(tested.plugin(Raft)), machine = machine))
        }
    }

    suspend fun <R> withMembers(started: List<String> = members, block: suspend (List<Member>) -> R): R =
        joined(started = started, joined = emptyList(), block = block)

    suspend fun leaderOf(started: List<Member>): Member {
        val leaders = started.map { member ->
            val status = member.node.status
            status.filter { found -> found.role == Role.Leader }.map { _ -> member }
        }
        return leaders.merge().first()
    }

    private suspend fun <R> joined(started: List<String>, joined: List<Member>, block: suspend (List<Member>) -> R): R {
        val next = started.firstOrNull() ?: return block(joined)
        val rest = started.drop(1)
        return withMember(next) { member -> joined(started = rest, joined = joined + member, block = block) }
    }

    private fun peersOf(name: String): List<String> = members.filter { peer -> peer != name }

    private fun idOf(name: String): NodeId = NodeId(members.indexOf(name) + 1L)

    private companion object {
        private val TICK: Duration = 20.milliseconds
    }
}
