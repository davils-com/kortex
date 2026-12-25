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

import com.davils.kore.core.outcome.getOrNull
import com.davils.kore.core.principal.principal
import com.davils.kore.core.principal.withPrincipal
import com.davils.kortex.controlplane.ControlPlaneEvent
import com.davils.kortex.controlplane.fixture.FIRST
import com.davils.kortex.controlplane.fixture.OPERATOR
import com.davils.kortex.controlplane.fixture.SECOND
import com.davils.kortex.controlplane.internal.cache.fixture.awaitThat
import com.davils.kortex.controlplane.internal.cache.fixture.cached
import com.davils.kortex.controlplane.internal.cache.fixture.deskOf
import com.davils.kortex.controlplane.internal.cache.fixture.named
import com.davils.kortex.controlplane.internal.cache.fixture.names
import com.davils.kortex.controlplane.internal.cache.fixture.restored
import com.davils.kortex.controlplane.internal.cache.fixture.stored
import com.davils.kortex.controlplane.internal.registry.Change
import com.davils.kortex.controlplane.internal.registry.Kinds
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRole
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val WORK_AFTER_BACKUP: Int = 5
private const val SMALLER: Long = 3L
private const val SEEN: Long = 7L
private const val CLUSTER: Long = 1L
private const val OTHER_CLUSTER: Long = 2L

private val patience: Duration = 5.seconds
private val limits: CacheLimits = CacheLimits(
    bookmarkInterval = 20.milliseconds,
    confirming = Confirming(interval = 50.milliseconds, patience = 200.milliseconds),
)

class RewoundCacheTest : FunSpec({
    context("a cache whose etcd was restored from a backup") {
        test("cancels its watches, names the revision that went back and serves what etcd holds now") {
            restored { given ->
                val events = CopyOnWriteArrayList<ControlPlaneEvent>()
                val cache = Cache(namespace = given.etcd, kind = Kinds.roles, limits = limits, report = events::add)
                val running = launch { cache.run() }
                awaitThat { cache.isSynced }
                val worked = List(WORK_AFTER_BACKUP) { index -> "reader-$index" }
                worked.forEach { name -> given.before.stored(name) }
                awaitThat { cache.names() == worked.toSet() }
                val seen = cache.snapshot.revision
                val watched = async { cache.watch(after = null).toList() }
                awaitThat { cache.watchers == 1 }
                given.after.put(named(SECOND)).getOrNull()
                given.etcd.isRestored = true
                val received = withTimeout(patience) { watched.await() }
                received.last().shouldBeInstanceOf<Change.Cancelled>()
                awaitThat { cache.isSynced && cache.names() == setOf(SECOND) }
                given.after.delete(SECOND, version = null).getOrNull()
                awaitThat { cache.names().isEmpty() }
                running.cancelAndJoin()
                val rewound = events.filterIsInstance<ControlPlaneEvent.CacheRewound>().single()
                rewound.from shouldBe seen
                (rewound.revision < seen) shouldBe true
            }
        }
    }

    context("a watch of the API from a revision etcd does not have") {
        test("is cancelled, so that its reader lists again, while one from the current revision is taken") {
            cached(limits) { given ->
                awaitThat { given.cache.isSynced }
                given.roles.put(named(FIRST)).getOrNull()
                val desk = deskOf(given, given.cache)
                val latest = checkNotNull(given.roles.revision().getOrNull())

                suspend fun firstAfter(revision: Long): Change<ControlPlaneRole>? {
                    val watched = withPrincipal(principal(OPERATOR)) { desk.watch(after = revision) }
                    return withTimeout(patience) { watched.getOrNull()?.first() }
                }
                firstAfter(latest + 1L).shouldBeInstanceOf<Change.Cancelled>()
                firstAfter(latest).shouldBeInstanceOf<Change.Bookmark>()
            }
        }
    }

    context("the head of etcd") {
        test("went back when it is smaller than what was seen or of another cluster") {
            val seen = Snapshot.empty<String>(cluster = CLUSTER).changed(revision = SEEN)
            Head(revision = SEEN, cluster = CLUSTER).isRewoundFrom(seen) shouldBe false
            Head(revision = SMALLER, cluster = CLUSTER).isRewoundFrom(seen) shouldBe true
            Head(revision = SEEN, cluster = OTHER_CLUSTER).isRewoundFrom(seen) shouldBe true
            Head(revision = SEEN, cluster = CLUSTER).isRewoundFrom(Snapshot.empty<String>()) shouldBe false
        }
    }
})
