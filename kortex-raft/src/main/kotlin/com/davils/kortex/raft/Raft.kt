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

import com.davils.kapi.runtime.server.mount
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kortex.client.Clients
import com.davils.kortex.core.plugin.Plugin
import com.davils.kortex.core.plugin.createPlugin
import com.davils.kortex.raft.api.server.RaftPeersRoutes
import com.davils.kortex.raft.internal.transport.Couriers
import com.davils.kortex.raft.internal.transport.Delivery
import com.davils.kortex.raft.internal.transport.PeerTransport
import com.davils.kortex.raft.internal.transport.Receiver
import com.davils.kortex.server.Exposure
import com.davils.kortex.server.RouteContribution
import com.davils.kortex.server.Routes
import kotlinx.coroutines.CompletableDeferred

private const val STOP_TASK: String = "raft.stop"

/**
 * A member of a Raft group run by a service: the node of [raftNode] in the scope, on the dispatcher and with the
 * randomness of the service, its messages sent through the plugin [Clients] to the targets of its peers, and the API
 * of `raft.yaml` served on its mesh and IPC listeners, never on a public one.
 *
 * The instance is the [RaftNode]. Its state machine is the one the description of the member names, or the one another
 * plugin contributes to [RaftMachines], such as the replicated store; a service runs one group. A message that
 * arrives is handed on only when the principal that sent it is the one the sender is configured with; a snapshot is
 * sent in chunks and assembled within [Limits.MAX_SNAPSHOT_BYTES]. The node starts once every plugin of the service
 * started and stops in the stop phase of its shutdown.
 *
 * @since 1.0.0
 */
public val Raft: Plugin<RaftGroupBuilder, RaftGroupConfiguration, RaftNode> =
    createPlugin(name = "raft", configuration = ::RaftGroupBuilder) {
        val settings = configuration
        val clients = optional(Clients)
        val machines = collect(RaftMachines)
        val member = CompletableDeferred<RaftNode>()
        val principals = settings.peers.mapValues { (_, peer) -> peer.principal }
        val receiver = Receiver(sink = { message -> member.await().receive(message) }, principals = principals)
        contribute(Routes, RouteContribution(setOf(Exposure.Mesh, Exposure.Ipc)) { mount(RaftPeersRoutes(receiver)) })
        shutdown { instance ->
            stop {
                task(STOP_TASK) { action { instance.stop() } }
            }
        }
        start {
            val delivery = Delivery(
                capacity = settings.outbox,
                batchBytes = settings.batchBytes,
                chunkBytes = settings.chunkBytes,
                timeout = settings.timeout,
            )
            val couriers = Couriers(peers = settings.peers, clients = { clients.get() })
            val transport = PeerTransport(
                scope = scope,
                dispatcher = dispatcher,
                couriers = couriers::of,
                delivery = delivery,
            )
            val contributed = machines.all()
            check(contributed.size <= 1) { "Only one plugin may hand the group its state machine" }
            val node = raftNode(scope = scope, dispatcher = dispatcher, entropy = entropy) {
                settings.node(this)
                this.transport = transport
                contributed.firstOrNull()?.let { found ->
                    check(machine == null) { "The member names a state machine and a plugin hands it another" }
                    machine = found
                }
            }
            member.complete(node)
            node
        }
        started {
            val outcome = member.await().start()
            outcome.failureOrNull()?.let { failure -> error("The member of the group did not start: $failure") }
        }
    }
