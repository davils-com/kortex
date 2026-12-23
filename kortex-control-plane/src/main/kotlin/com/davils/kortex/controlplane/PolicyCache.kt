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

package com.davils.kortex.controlplane

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.controlplane.internal.cache.Cache
import com.davils.kortex.controlplane.internal.registry.Change
import com.davils.kortex.controlplane.internal.registry.Kinds
import com.davils.kortex.network.api.controlplane.model.ControlPlaneAccessPolicy
import com.davils.kvant.core.EtcdClient
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.map

/**
 * A watch cache of the access policies, built as the control plane builds the cache of every kind, so that the
 * benchmarks of Kortex can measure how fast a change reaches its watchers.
 *
 * Shared between the modules of Kortex; not meant for consumers. Thread-safe.
 *
 * @param client the client of etcd the cache reads through.
 * @since 1.0.0
 */
@DavilsInternal
public class PolicyCache(client: EtcdClient) {
    private val cache: Cache<ControlPlaneAccessPolicy> = Cache(client, Kinds.accessPolicies)

    /**
     * Whether the cache holds what etcd held at a revision and follows its changes.
     *
     * @since 1.0.0
     */
    public val isSynced: Boolean get() = cache.isSynced

    /**
     * How many watchers the cache serves now.
     *
     * @since 1.0.0
     */
    public val watchers: Int get() = cache.watchers

    /**
     * Fills the cache and follows etcd until the caller cancels it, syncing again after every failure.
     *
     * @return never.
     * @since 1.0.0
     */
    public suspend fun run(): Nothing = cache.run()

    /**
     * Follows the changes of the access policies from now on, as a watch of the control plane does.
     *
     * @return the revision of every put and delete, until the cache evicts the watcher.
     * @since 1.0.0
     */
    public fun revisions(): Flow<Long> {
        val changes = cache.watch(after = null)
        return changes.filterIsInstance<Change.Mutation<ControlPlaneAccessPolicy>>().map { change -> change.revision }
    }
}
