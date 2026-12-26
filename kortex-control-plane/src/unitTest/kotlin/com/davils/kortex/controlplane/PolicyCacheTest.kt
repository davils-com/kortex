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
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.controlplane.fixture.ORDERS
import com.davils.kortex.controlplane.fixture.PAYMENTS
import com.davils.kortex.controlplane.internal.registry.Kinds
import com.davils.kortex.controlplane.internal.registry.Resources
import com.davils.kortex.fixture.etcd.withClient
import com.davils.kortex.fixture.etcd.withMemoryEtcd
import com.davils.kortex.network.api.controlplane.model.ControlPlaneAccessPolicy
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMetadata
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class PolicyCacheTest : FunSpec({
    context("the watch cache of the access policies") {
        test("syncs and hands every watcher the revision of a change") {
            withMemoryEtcd { memory ->
                memory.withClient { etcd ->
                    val cache = PolicyCache(etcd)
                    val running = launch { cache.run() }
                    withTimeout(20.seconds) {
                        while (!cache.isSynced) delay(10.milliseconds)
                    }
                    val seen = async(start = CoroutineStart.UNDISPATCHED) { cache.revisions().first() }
                    cache.watchers shouldBe 1
                    val policy = ControlPlaneAccessPolicy(
                        metadata = ControlPlaneMetadata(name = "orders-to-payments"),
                        target = PAYMENTS,
                        sources = listOf(ORDERS),
                    )
                    val written = Resources(etcd, Kinds.accessPolicies).put(policy)
                    seen.await() shouldBe written.getOrNull()?.run { metadata.resourceVersion }
                    running.cancelAndJoin()
                }
            }
        }
    }
})
