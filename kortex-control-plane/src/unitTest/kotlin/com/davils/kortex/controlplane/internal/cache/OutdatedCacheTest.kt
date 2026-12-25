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

package com.davils.kortex.controlplane.internal.cache

import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.getOrNull
import com.davils.kore.core.principal.principal
import com.davils.kore.core.principal.withPrincipal
import com.davils.kortex.controlplane.ControlPlaneEvent
import com.davils.kortex.controlplane.ControlPlaneFailure
import com.davils.kortex.controlplane.fixture.FIRST
import com.davils.kortex.controlplane.fixture.OPERATOR
import com.davils.kortex.controlplane.fixture.SECOND
import com.davils.kortex.controlplane.internal.api.Desk
import com.davils.kortex.controlplane.internal.cache.fixture.awaitThat
import com.davils.kortex.controlplane.internal.cache.fixture.cached
import com.davils.kortex.controlplane.internal.cache.fixture.deskOf
import com.davils.kortex.controlplane.internal.cache.fixture.named
import com.davils.kortex.controlplane.internal.cache.fixture.names
import com.davils.kortex.controlplane.internal.cache.fixture.restarted
import com.davils.kortex.controlplane.internal.registry.Change
import com.davils.kortex.controlplane.internal.registry.Kinds
import com.davils.kortex.controlplane.internal.registry.Resources
import com.davils.kortex.fixture.etcd.withClient
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRole
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.withTimeout
import kotlinx.io.bytestring.encodeToByteString
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private val patience: Duration = 5.seconds
private val limits: CacheLimits = CacheLimits(
    bookmarkInterval = 20.milliseconds,
    confirming = Confirming(interval = 50.milliseconds, patience = 200.milliseconds),
)

private suspend fun Desk<ControlPlaneRole>.refusal(): ControlPlaneFailure? {
    val watched = withPrincipal(principal(OPERATOR)) { watch(after = null) }
    return watched.failureOrNull()
}

class OutdatedCacheTest : FunSpec({
    context("a cache that lost etcd while another control plane still has it") {
        test("ends its watches and takes no new ones, so that a watcher learns of a withdrawal elsewhere") {
            cached { given ->
                val events = CopyOnWriteArrayList<ControlPlaneEvent>()
                given.roles.put(named(FIRST)).getOrNull()
                given.restarted(limits, report = events::add) { cache ->
                    awaitThat { cache.names() == setOf(FIRST) && cache.isSynced }
                    val desk = deskOf(given, cache)
                    desk.refusal() shouldBe null
                    val watched = async { cache.watch(after = null).toList() }
                    awaitThat { cache.watchers == 1 }
                    given.etcd.isBroken = true
                    given.memory.withClient { healthy ->
                        val deleted = Resources(healthy, Kinds.roles).delete(FIRST, version = null)
                        deleted.getOrNull() shouldBe Unit
                    }
                    val received = withTimeout(patience) { watched.await() }
                    received.filterIsInstance<Change.Cancelled>().shouldBeEmpty()
                    cache.isSynced shouldBe false
                    desk.refusal() shouldBe ControlPlaneFailure.Unavailable
                    given.etcd.isBroken = false
                    awaitThat { cache.isSynced && cache.names().isEmpty() }
                    desk.refusal() shouldBe null
                }
                events.map { event -> event::class } shouldBe listOf(
                    ControlPlaneEvent.CacheSynced::class,
                    ControlPlaneEvent.CacheOutdated::class,
                    ControlPlaneEvent.CacheSynced::class,
                )
            }
        }

        test("keeps its watches while etcd confirms it and other kinds are written") {
            cached { given ->
                given.restarted(limits) { cache ->
                    awaitThat { cache.isSynced }
                    val watched = async { cache.watch(after = null).toList() }
                    val key = SECOND.encodeToByteString()
                    repeat(times = 10) {
                        given.etcd.kv.put(key = key, value = key)
                        delay(limits.confirming.interval)
                    }
                    cache.isOutdated shouldBe false
                    watched.isActive shouldBe true
                    watched.cancel()
                }
            }
        }
    }
})
