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

package com.davils.kortex.controlplane.internal.cache.fixture

import com.davils.kortex.controlplane.ControlPlaneEvent
import com.davils.kortex.controlplane.internal.cache.Cache
import com.davils.kortex.controlplane.internal.cache.CacheLimits
import com.davils.kortex.controlplane.internal.registry.Kinds
import com.davils.kortex.controlplane.internal.registry.Resources
import com.davils.kortex.fixture.etcd.BrokenEtcd
import com.davils.kortex.fixture.etcd.MemoryEtcd
import com.davils.kortex.fixture.etcd.withClient
import com.davils.kortex.fixture.etcd.withMemoryEtcd
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRole
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class Cached(
    val cache: Cache<ControlPlaneRole>,
    val roles: Resources<ControlPlaneRole>,
    val etcd: BrokenEtcd,
    val memory: MemoryEtcd,
)

internal suspend fun cached(limits: CacheLimits = CacheLimits(), block: suspend CoroutineScope.(Cached) -> Unit) {
    withMemoryEtcd { memory ->
        memory.withClient { etcd ->
            coroutineScope {
                val cache = Cache(etcd, Kinds.roles, limits)
                val roles = Resources(etcd, Kinds.roles)
                val running = launch { cache.run() }
                try {
                    block(Cached(cache = cache, roles = roles, etcd = etcd, memory = memory))
                } finally {
                    withContext(NonCancellable) { running.cancelAndJoin() }
                }
            }
        }
    }
}

internal suspend fun Cached.restarted(
    limits: CacheLimits = CacheLimits(),
    report: (ControlPlaneEvent) -> Unit = {},
    block: suspend (Cache<ControlPlaneRole>) -> Unit,
) {
    coroutineScope {
        val cache = Cache(namespace = etcd, kind = Kinds.roles, limits = limits, report = report)
        val running = launch { cache.run() }
        try {
            block(cache)
        } finally {
            withContext(NonCancellable) { running.cancelAndJoin() }
        }
    }
}
