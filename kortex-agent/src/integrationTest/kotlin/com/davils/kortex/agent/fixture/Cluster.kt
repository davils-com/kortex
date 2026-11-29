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

package com.davils.kortex.agent.fixture

import com.davils.kortex.client.Clients
import com.davils.kortex.raft.Membership
import com.davils.kortex.raft.NodeId
import com.davils.kortex.raft.Raft
import com.davils.kortex.store.Store
import com.davils.kortex.testing.withTestService
import com.davils.krypt.keystore.Identity
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

private val tick: Duration = 20.milliseconds

internal suspend fun <R> Root.withCluster(
    names: List<String>,
    validity: Duration,
    block: suspend (List<ControlPlaneNode>) -> R,
): R {
    val identities = names.associateWith { name -> identityOf(name) }
    val peers = Peers()
    return joined(
        cluster = Cluster(names = names, identities = identities, validity = validity, peers = peers),
        waiting = names,
        joined = emptyList(),
        block = block,
    )
}

private class Cluster(
    val names: List<String>,
    val identities: Map<String, Identity>,
    val validity: Duration,
    val peers: Peers,
)

private fun Cluster.idOf(name: String): NodeId = NodeId(names.indexOf(name) + 1L)

private suspend fun <R> Root.joined(
    cluster: Cluster,
    waiting: List<String>,
    joined: List<ControlPlaneNode>,
    block: suspend (List<ControlPlaneNode>) -> R,
): R {
    val name = waiting.firstOrNull() ?: return block(joined)
    val identity = cluster.identities.getValue(name)
    val others = cluster.names.filter { peer -> peer != name }
    val membership = Membership(cluster.names.map { peer -> cluster.idOf(peer) }.toSet())
    return withTestService(name = name, configure = {
        controlPlane(identity = identity, validity = cluster.validity, recorded = cluster.identities.values.toList())
        install(Clients) {
            tls = meshClient(identity)
            discovery = cluster.peers
            others.forEach { peer -> target(peer) { } }
        }
        install(Raft) {
            node {
                id = cluster.idOf(name)
                members = membership
                tick = com.davils.kortex.agent.fixture.tick
            }
            others.forEach { peer ->
                peer(cluster.idOf(peer), principal = trustDomain.idOf("service", peer).text, via = peer)
            }
        }
        install(Store) { isReplicated = true }
    }) { tested ->
        val node = nodeOf(name, tested)
        cluster.peers.started(node)
        joined(cluster = cluster, waiting = waiting.drop(1), joined = joined + node, block = block)
    }
}
