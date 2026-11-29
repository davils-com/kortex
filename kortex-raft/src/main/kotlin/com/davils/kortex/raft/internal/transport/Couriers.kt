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

package com.davils.kortex.raft.internal.transport

import com.davils.kortex.client.ServiceClients
import com.davils.kortex.raft.NodeId
import com.davils.kortex.raft.RaftPeer
import com.davils.kortex.raft.api.client.RaftPeersClient

internal class Couriers(private val peers: Map<Long, RaftPeer>, private val clients: () -> ServiceClients?) {
    fun of(node: NodeId): Courier? {
        val peer = peers[node.value] ?: return null
        val api = clients()?.api(peer.via) {
            isDefaultResilience = false
            isDefaultProtection = false
        }
        return api?.let { found -> ClientCourier(RaftPeersClient(found)) }
    }
}
