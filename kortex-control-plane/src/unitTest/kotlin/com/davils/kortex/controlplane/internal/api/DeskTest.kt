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

package com.davils.kortex.controlplane.internal.api

import com.davils.kollect.core.health.Health
import com.davils.kollect.core.health.HealthStatus
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.getOrNull
import com.davils.kore.core.principal.principal
import com.davils.kore.core.principal.withPrincipal
import com.davils.kortex.controlplane.ControlPlaneFailure
import com.davils.kortex.controlplane.fixture.FIRST
import com.davils.kortex.controlplane.fixture.OPERATOR
import com.davils.kortex.controlplane.fixture.ORDERS_ID
import com.davils.kortex.controlplane.fixture.SECOND
import com.davils.kortex.controlplane.fixture.bindingOf
import com.davils.kortex.controlplane.fixture.roleOf
import com.davils.kortex.controlplane.fixture.withEtcdParts
import com.davils.kortex.controlplane.internal.cache.Cache
import com.davils.kortex.controlplane.internal.cache.CacheLimits
import com.davils.kortex.controlplane.internal.cache.healthOf
import com.davils.kortex.controlplane.internal.registry.Change
import com.davils.kortex.controlplane.internal.registry.Kinds
import com.davils.kortex.fixture.etcd.BrokenEtcd
import com.davils.kortex.network.api.controlplane.model.ControlPlaneKind
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRole
import com.davils.kortex.network.api.controlplane.model.ControlPlaneVerb
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.io.bytestring.encodeToByteString
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val GARBAGE: String = "not json"
private const val READER: String = "reader"

private fun readerOf(name: String): ControlPlaneRole = roleOf(name, ControlPlaneKind.ROLES, ControlPlaneVerb.LIST)

private suspend fun awaitThat(condition: () -> Boolean) {
    withTimeout(20.seconds) {
        while (!condition()) delay(10.milliseconds)
    }
}

private suspend fun <R> asOperator(block: suspend () -> R): R = withPrincipal(principal(OPERATOR)) { block() }

private suspend fun withCaches(block: suspend CoroutineScope.(Parts) -> Unit) = withEtcdParts { parts, _, _ ->
    coroutineScope {
        val running = parts.caches.map { cache -> launch { cache.run() } }
        try {
            awaitThat { parts.caches.all { cache -> cache.isSynced } }
            block(parts)
        } finally {
            withContext(NonCancellable) { running.forEach { job -> job.cancelAndJoin() } }
        }
    }
}

class DeskTest : FunSpec({
    context("a desk whose cache is synced") {
        test("lists from the cache once it saw the revision of etcd") {
            withCaches { parts ->
                parts.roles.put(readerOf(FIRST))
                val listed = checkNotNull(asOperator { parts.roleDesk.list() }.getOrNull())
                listed.items.map { role -> role.metadata.name } shouldBe listOf(FIRST)
            }
        }

        test("reads and lists at a revision it reached without asking etcd") {
            withCaches { parts ->
                val written = checkNotNull(parts.roles.put(readerOf(FIRST)).getOrNull())
                val revision = checkNotNull(written.metadata.resourceVersion)
                awaitThat { parts.roleCache.snapshot.revision >= revision }
                val counted = parts.client as BrokenEtcd
                counted.forgetCalls()
                asOperator { parts.roleDesk.get(FIRST, minVersion = revision) }.getOrNull() shouldBe written
                asOperator { parts.roleDesk.get(SECOND, minVersion = revision) } shouldBe
                    Outcome.Failure(ControlPlaneFailure.Missing)
                val listed = asOperator { parts.roleDesk.list(minVersion = revision) }.getOrNull()
                listed?.items shouldBe listOf(written)
                counted.calls shouldBe emptyMap()
            }
        }

        test("reads etcd behind a bulkhead while its cache has not reached the revision") {
            withCaches { parts ->
                val written = checkNotNull(parts.roles.put(readerOf(FIRST)).getOrNull())
                val revision = checkNotNull(written.metadata.resourceVersion)
                val idle = Cache(parts.client, Kinds.roles, CacheLimits(listWait = 10.milliseconds))
                val deskOf = { taken: Int ->
                    Desk(
                        resources = parts.roles,
                        kind = Kinds.roles,
                        authorizer = parts.authorizer,
                        cache = idle,
                        fallbacks = Semaphore(permits = 1, acquiredPermits = taken),
                    )
                }
                asOperator { deskOf(1).list() } shouldBe Outcome.Failure(ControlPlaneFailure.Unavailable)
                asOperator { deskOf(0).list() }.getOrNull()?.items shouldBe listOf(written)
                asOperator { deskOf(0).get(FIRST, minVersion = revision) }.getOrNull() shouldBe written
            }
        }

        test("refuses a list past its bound instead of cutting it") {
            withCaches { parts ->
                parts.roles.put(readerOf(FIRST))
                val bounded = Desk(
                    resources = parts.roles,
                    kind = Kinds.roles,
                    authorizer = parts.authorizer,
                    cache = parts.roleCache,
                    maxListed = 0,
                )
                asOperator { bounded.list() } shouldBe Outcome.Failure(ControlPlaneFailure.Unavailable)
            }
        }

        test("watches from the cache") {
            withCaches { parts ->
                val watched = asOperator { parts.roleDesk.watch(after = null) }.getOrNull()
                val changes = checkNotNull(watched)
                val first = launch {
                    val put = changes.first().shouldBeInstanceOf<Change.Put<ControlPlaneRole>>()
                    put.resource.metadata.name shouldBe SECOND
                }
                delay(50.milliseconds)
                parts.roles.put(readerOf(SECOND))
                first.join()
            }
        }

        test("takes no watch once its cache serves its most") {
            withCaches { parts ->
                val desk = Desk(
                    resources = parts.roles,
                    kind = Kinds.roles,
                    authorizer = parts.authorizer,
                    cache = Cache(parts.client, Kinds.roles, CacheLimits(maxSubscribers = 0)),
                )
                asOperator { desk.watch(after = null) } shouldBe Outcome.Failure(ControlPlaneFailure.Exhausted)
            }
        }

        test("cancels a watch from a revision etcd never had, and keeps it while etcd cannot tell") {
            withCaches { parts ->
                val written = checkNotNull(parts.roles.put(readerOf(FIRST)).getOrNull())
                val revision = checkNotNull(written.metadata.resourceVersion)
                awaitThat { parts.roleCache.snapshot.revision >= revision }
                val beyond = checkNotNull(asOperator { parts.roleDesk.watch(after = revision + 1) }.getOrNull())
                val ended = withTimeout(20.seconds) { beyond.toList() }
                ended.single().shouldBeInstanceOf<Change.Cancelled>()
                val broken = parts.client as BrokenEtcd
                broken.failing = setOf("range")
                val kept = checkNotNull(asOperator { parts.roleDesk.watch(after = revision + 1) }.getOrNull())
                val first = async { withTimeout(20.seconds) { kept.first() } }
                awaitThat { parts.roleCache.watchers == 1 }
                parts.roles.put(readerOf(SECOND))
                parts.roles.put(readerOf(READER))
                val change = first.await().shouldBeInstanceOf<Change.Put<ControlPlaneRole>>()
                change.resource.metadata.name shouldBe READER
            }
        }

        test("refuses a resource under another name, at another version and a change that does not apply") {
            withCaches { parts ->
                val written = checkNotNull(parts.roles.put(readerOf(FIRST)).getOrNull())
                asOperator { parts.roleDesk.put(FIRST, readerOf(SECOND)) } shouldBe
                    Outcome.Failure(ControlPlaneFailure.Invalid)
                asOperator { parts.roleDesk.put(FIRST, readerOf(FIRST)) } shouldBe
                    Outcome.Failure(ControlPlaneFailure.Conflict)
                asOperator { parts.roleDesk.changed(FIRST, ControlPlaneVerb.PUT) { _ -> null } } shouldBe
                    Outcome.Failure(ControlPlaneFailure.Conflict)
                asOperator { parts.roleDesk.changed(SECOND, ControlPlaneVerb.PUT) { role -> role } } shouldBe
                    Outcome.Failure(ControlPlaneFailure.Missing)
                val kept = parts.roles.get(FIRST).getOrNull()
                kept?.resource shouldBe written
            }
        }

        test("ends every watch and takes no new one once the watches are closed") {
            withCaches { parts ->
                val watched = checkNotNull(asOperator { parts.roleDesk.watch(after = null) }.getOrNull())
                val seen = async { watched.toList() }
                awaitThat { parts.roleCache.watchers == 1 }
                parts.watchers.close()
                val changes = withTimeout(20.seconds) { seen.await() }
                changes.single().shouldBeInstanceOf<Change.Cancelled>()
                awaitThat { parts.roleCache.watchers == 0 }
                parts.watchers.heldBy(OPERATOR) shouldBe 0
                asOperator { parts.roleDesk.watch(after = null) } shouldBe
                    Outcome.Failure(ControlPlaneFailure.Exhausted)
            }
        }

        test("tells an entry that is no resource from a missing one, and deletes it") {
            withCaches { parts ->
                val key = Kinds.roles.keyOf(FIRST)
                val written = parts.client.kv.put(key, GARBAGE.encodeToByteString())
                val revision = written.header.revision
                asOperator { parts.roleDesk.get(FIRST) } shouldBe Outcome.Failure(ControlPlaneFailure.Unreadable)
                asOperator { parts.roleDesk.get(FIRST, minVersion = revision) } shouldBe
                    Outcome.Failure(ControlPlaneFailure.Unreadable)
                asOperator { parts.roleDesk.delete(FIRST, version = null) } shouldBe Outcome.Success(Unit)
                asOperator { parts.roleDesk.put(FIRST, readerOf(FIRST)) }.shouldBeInstanceOf<Outcome.Success<*>>()
            }
        }

        test("authorizes by the roles and bindings it holds, without asking etcd") {
            withCaches { parts ->
                parts.roles.put(readerOf(READER))
                parts.roleBindings.put(bindingOf(name = READER, role = READER, subject = ORDERS_ID))
                awaitThat {
                    parts.bindingCache.snapshot.items
                        .isNotEmpty() &&
                        parts.roleCache.snapshot.items
                            .isNotEmpty()
                }
                val listed = withPrincipal(principal(ORDERS_ID)) { parts.roleDesk.list() }
                checkNotNull(listed.getOrNull()).items.size shouldBe 1
            }
        }

        test("skips a value that is no resource") {
            withCaches { parts ->
                val key = Kinds.roles.keyOf(FIRST)
                parts.client.kv.put(key, GARBAGE.encodeToByteString())
                parts.roles.put(readerOf(SECOND))
                awaitThat { parts.roleCache.snapshot.items.keys == setOf(SECOND) }
            }
        }
    }

    context("a cache that starts on a value that is no resource") {
        test("loads the rest and leaves the value out") {
            withEtcdParts { parts, _, _ ->
                parts.client.kv.put(key = Kinds.roles.keyOf(FIRST), value = GARBAGE.encodeToByteString())
                parts.roles.put(readerOf(SECOND))
                coroutineScope {
                    val running = launch { parts.roleCache.run() }
                    awaitThat { parts.roleCache.isSynced }
                    parts.roleCache.snapshot.items.keys shouldBe setOf(SECOND)
                    running.cancelAndJoin()
                }
            }
        }
    }

    context("the health of the caches") {
        test("is up once every cache synced and down before") {
            withEtcdParts { parts, etcd, _ ->
                healthOf(parts.caches).status shouldBe HealthStatus.Down
                val idle = Cache(namespace = etcd, kind = Kinds.roles)
                healthOf(emptyList()) shouldBe Health.Up
                healthOf(listOf(idle)).status shouldBe HealthStatus.Down
                val refused = idle.watch(after = null)
                refused.first().shouldBeInstanceOf<Change.Cancelled>()
            }
        }
    }
})
