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

package com.davils.kortex.store

import com.davils.kapi.runtime.server.mount
import com.davils.kortex.core.plugin.Dependency
import com.davils.kortex.core.plugin.Plugin
import com.davils.kortex.core.plugin.createPlugin
import com.davils.kortex.raft.Raft
import com.davils.kortex.raft.RaftMachines
import com.davils.kortex.raft.RaftNode
import com.davils.kortex.server.Exposure
import com.davils.kortex.server.RouteContribution
import com.davils.kortex.server.Routes
import com.davils.kortex.store.api.server.StoreKvRoutes
import com.davils.kortex.store.api.server.StoreLeasesRoutes
import com.davils.kortex.store.api.server.StoreStatusRoutes
import com.davils.kortex.store.api.server.StoreWatchRoutes
import com.davils.kortex.store.internal.LocalStore
import com.davils.kortex.store.internal.api.Callers
import com.davils.kortex.store.internal.api.KvApi
import com.davils.kortex.store.internal.api.LeasesApi
import com.davils.kortex.store.internal.api.StatusApi
import com.davils.kortex.store.internal.api.WatchApi
import com.davils.kortex.store.internal.replication.Replica
import com.davils.kortex.store.internal.replication.ReplicatedStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val CLOSE_TASK: String = "store.close"

/**
 * The store of a service in the manner of etcd, kept in the memory of the service: revisions, ranges, transactions,
 * watches from a revision on, leases with a time to live and compaction, within a quota.
 *
 * The instance is [KeyValueStore]. When the service runs a [com.davils.kortex.server.Server], the store serves the
 * API of `store.yaml` on its mesh and IPC listeners, never on a public one: every call runs for the principal of its
 * peer, a mesh peer by its SPIFFE id and an IPC peer as `ipc:<user>`, and may do only what the grants of the store
 * permit, which by default is nothing. Leases end on the time source of the pipeline, their identities come from its
 * randomness, and the check that ends them runs in the scope of the service. The store is closed in the stop phase of
 * the shutdown: every watch ends with [StoreFailure.Closed] and every later call fails with it. Nothing is written
 * to the file system, so the keys end with the service.
 *
 * A replicated store ([StoreBuilder.isReplicated]) keeps its keys in the group of the plugin `Raft` of the service
 * instead, as its state machine: every write is a command of the log that a majority of the group must take, on any
 * member, which hands it to the leader; every range and lease waits for ReadIndex, so it sees every write that
 * completed before it; every member serves its watches from the writes it applied. Only the leader ends leases whose
 * time passed, and a new leader gives every lease its whole time to live again. A write whose fate the member lost
 * fails with [StoreFailure.Indeterminate], a call the group cannot take now with [StoreFailure.Unavailable].
 *
 * @since 1.0.0
 */
public val Store: Plugin<StoreBuilder, StoreConfiguration, KeyValueStore> =
    createPlugin(name = "store", configuration = ::StoreBuilder) {
        val settings = configuration
        val store = CompletableDeferred<KeyValueStore>()
        val callers = Callers { caller -> store.await().clientFor(caller) }
        val replica = Replica()
        val raft: Dependency<RaftNode?> = when (settings.isReplicated) {
            true -> requires(Raft)
            false -> optional(Raft)
        }
        if (settings.isReplicated) contribute(RaftMachines, replica)
        contribute(
            Routes,
            RouteContribution(setOf(Exposure.Mesh, Exposure.Ipc)) {
                mount(StoreKvRoutes(KvApi(callers)))
                mount(StoreWatchRoutes(WatchApi(callers)))
                mount(StoreLeasesRoutes(LeasesApi(callers)))
                mount(StoreStatusRoutes(StatusApi(callers)))
            },
        )
        shutdown { instance ->
            stop {
                task(CLOSE_TASK) { action { instance.close() } }
            }
        }
        start {
            val node = raft.get()?.takeIf { settings.isReplicated }
            val backend = node?.let { member ->
                ReplicatedStore(configuration = settings, timeSource = timeSource, entropy = entropy, node = member)
                    .also(replica::bind)
            } ?: LocalStore(configuration = settings, timeSource = timeSource, entropy = entropy)
            scope.launch(dispatcher) {
                while (backend.isOpen) {
                    delay(settings.leaseCheck)
                    backend.expire()
                }
            }
            KeyValueStore(configuration = settings, local = backend).also(store::complete)
        }
    }
