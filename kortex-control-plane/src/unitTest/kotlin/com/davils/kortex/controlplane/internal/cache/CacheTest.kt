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

import com.davils.kollect.core.meterRegistry
import com.davils.kollect.core.snapshot.GaugePoint
import com.davils.kollect.core.snapshot.SumPoint
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.controlplane.ControlPlaneEvent
import com.davils.kortex.controlplane.fixture.FIRST
import com.davils.kortex.controlplane.fixture.SECOND
import com.davils.kortex.controlplane.internal.cache.fixture.HeldDispatcher
import com.davils.kortex.controlplane.internal.cache.fixture.awaitThat
import com.davils.kortex.controlplane.internal.cache.fixture.cached
import com.davils.kortex.controlplane.internal.cache.fixture.named
import com.davils.kortex.controlplane.internal.cache.fixture.names
import com.davils.kortex.controlplane.internal.cache.fixture.restarted
import com.davils.kortex.controlplane.internal.cache.fixture.stored
import com.davils.kortex.controlplane.internal.registry.Change
import com.davils.kortex.controlplane.internal.registry.Kinds
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRole
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.io.bytestring.encodeToByteString
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val THIRD: String = "third"
private const val FOURTH: String = "fourth"
private const val REPLAYED: Int = 3
private const val HERD: Int = 200
private const val LEASE_FACTOR: Int = 30

private val LAG: Duration = 2.seconds

private fun valueOf(point: Any): Double = (point as? SumPoint)?.value ?: (point as GaugePoint).value

class CacheTest : FunSpec({
    context("a cache of a kind") {
        test("holds what etcd held when it synced and follows every put and delete after it") {
            cached { given ->
                val cache = given.cache
                val roles = given.roles
                roles.put(named(FIRST))
                awaitThat { cache.isSynced && cache.names() == setOf(FIRST) }
                val second = roles.stored(SECOND)
                roles.delete(FIRST, version = null)
                awaitThat { cache.names() == setOf(SECOND) }
                cache.snapshot.items[SECOND] shouldBe second
                (cache.snapshot.revision >= checkNotNull(second.metadata.resourceVersion)) shouldBe true
            }
        }

        test("gives up on a revision that etcd never reaches") {
            cached(CacheLimits(listWait = 50.milliseconds)) { given ->
                awaitThat { given.cache.isSynced }
                given.cache.reached(revision = Long.MAX_VALUE).shouldBeNull()
            }
        }

        test("is reached at a revision etcd answered, and not at all before it synced") {
            cached { given ->
                val cache = given.cache
                val roles = given.roles
                val idle = Cache(namespace = given.etcd, kind = Kinds.roles)
                idle.reached(revision = 1L).shouldBeNull()
                awaitThat { cache.isSynced }
                roles.put(named(FIRST))
                val counted = roles.revision()
                val revision = counted.getOrNull().shouldNotBeNull()
                val reached = cache.reached(revision).shouldNotBeNull()
                reached.items.keys shouldBe setOf(FIRST)
            }
        }
    }

    context("an entry that is no resource") {
        test("is missing in a running cache as in one that starts, and each tells and counts it once") {
            cached { given ->
                val roles = given.roles
                val events = mutableListOf<ControlPlaneEvent>()
                given.restarted(report = { event -> events += event }) { running ->
                    val stored = roles.stored(FIRST)
                    awaitThat { running.names() == setOf(FIRST) }
                    val key = Kinds.roles.keyOf(FIRST)
                    val written = given.etcd.kv.put(key, "not json".encodeToByteString())
                    val revision = written.header.revision
                    awaitThat { running.names().isEmpty() }
                    given.restarted { started ->
                        awaitThat { started.isSynced }
                        started.names() shouldBe running.names()
                        started.snapshot.unreadable shouldBe running.snapshot.unreadable
                    }
                    val broken = events.filterIsInstance<ControlPlaneEvent.EntryUnreadable>()
                    broken.map { event -> event.name to event.revision } shouldBe listOf(FIRST to revision)
                    running.snapshot.unreadable shouldBe mapOf(FIRST to revision)
                    roles.delete(FIRST, version = null)
                    roles.put(stored.copy(metadata = stored.metadata.copy(resourceVersion = null)))
                    awaitThat { running.names() == setOf(FIRST) }
                    running.snapshot.unreadable shouldBe emptyMap()
                }
            }
        }
    }

    context("the meters of the caches") {
        test("show the resources, the revision, the watches, the evictions and the resyncs of each kind") {
            cached { given ->
                val cache = given.cache
                val meters = meterRegistry()
                meters.observe(listOf(cache))
                given.roles.put(named(FIRST))
                awaitThat { cache.names() == setOf(FIRST) }
                val families = meters.snapshot().families
                val values = families.associate { family ->
                    family.descriptor.name.value to family.points.sumOf { point -> valueOf(point) }
                }
                values["kortex.controlplane.cache.items"] shouldBe 1.0
                (checkNotNull(values["kortex.controlplane.cache.revision"]) > 0.0) shouldBe true
                values["kortex.controlplane.cache.unreadable"] shouldBe 0.0
                values["kortex.controlplane.watch.subscribers"] shouldBe 0.0
                values["kortex.controlplane.watch.evictions"] shouldBe 0.0
                values["kortex.controlplane.cache.resyncs"] shouldBe 0.0
            }
        }
    }

    context("a watch of the cache") {
        test("replays the changes after a revision it still holds and then follows new ones") {
            cached { given ->
                val cache = given.cache
                val roles = given.roles
                awaitThat { cache.isSynced }
                val start = cache.snapshot.revision
                roles.put(named(FIRST))
                roles.put(named(SECOND))
                awaitThat { cache.names().size == 2 }
                val watched = launch {
                    val replayed = cache.watch(after = start).take(REPLAYED)
                    val changes = replayed.toList()
                    changes.map { change -> (change as Change.Put).resource.metadata.name } shouldBe
                        listOf(FIRST, SECOND, THIRD)
                }
                roles.put(named(THIRD))
                watched.join()
            }
        }

        test("sends a bookmark of the revision it has seen while nothing changes") {
            cached(CacheLimits(bookmarkInterval = 50.milliseconds)) { given ->
                val cache = given.cache
                awaitThat { cache.isSynced }
                val first = cache.watch(after = null).first()
                first.shouldBeInstanceOf<Change.Bookmark>().revision shouldBe cache.snapshot.revision
            }
        }

        test("gets a change that arrives as the interval of the bookmarks ends, and no bookmark of it before") {
            cached(CacheLimits(bookmarkInterval = 100.milliseconds)) { given ->
                val cache = given.cache
                awaitThat { cache.isSynced }
                val dispatcher = HeldDispatcher()
                val received = CopyOnWriteArrayList<Change<*>>()
                val watched = launch(dispatcher) { cache.watch(after = null).collect(received::add) }
                awaitThat { received.isNotEmpty() }
                dispatcher.hold()
                val stored = given.roles.stored(FIRST)
                val written = checkNotNull(stored.metadata.resourceVersion)
                awaitThat { cache.names() == setOf(FIRST) }
                delay(300.milliseconds)
                dispatcher.release()
                awaitThat { received.any { change -> change.revision >= written } }
                watched.cancel()
                val first = received.first { change -> change.revision >= written }
                first.shouldBeInstanceOf<Change.Put<*>>().revision shouldBe written
            }
        }

        test("gets no change up to the revision it starts after when the cache is still behind that one") {
            cached { given ->
                val cache = given.cache
                awaitThat { cache.isSynced }
                val behind = cache.snapshot.revision
                val received = async(start = CoroutineStart.UNDISPATCHED) {
                    val changes = cache.watch(after = behind + 2L)
                    changes.filterIsInstance<Change.Put<ControlPlaneRole>>().first()
                }
                val names = listOf(FIRST, SECOND, THIRD)
                names.forEach { name -> given.roles.put(named(name)) }
                val put = withTimeout(20.seconds) { received.await() }
                put.resource.metadata.name shouldBe THIRD
                put.revision - behind shouldBe names.size.toLong()
            }
        }

        test("is cancelled when it starts before the oldest change the cache still holds") {
            cached(CacheLimits(maxHistory = 1)) { given ->
                val cache = given.cache
                val roles = given.roles
                awaitThat { cache.isSynced }
                val start = cache.snapshot.revision
                roles.put(named(FIRST))
                roles.put(named(SECOND))
                awaitThat { cache.names().size == 2 }
                val changes = cache.watch(after = start).toList()
                changes.single().shouldBeInstanceOf<Change.Cancelled>()
            }
        }

        test("is evicted when it falls behind, without holding up the others") {
            cached(CacheLimits(subscriberBuffer = 1)) { given ->
                val cache = given.cache
                val roles = given.roles
                awaitThat { cache.isSynced }
                val lagging = cache.watch(after = null)
                val ended = launch {
                    lagging.collect { change ->
                        if (change !is Change.Cancelled) delay(1.seconds)
                    }
                }
                delay(50.milliseconds)
                listOf(FIRST, SECOND, THIRD).forEach { name -> roles.put(named(name)) }
                withTimeout(20.seconds) { ended.join() }
                awaitThat { cache.names() == setOf(FIRST, SECOND, THIRD) }
            }
        }

        test("is refused once the cache serves its most watches") {
            cached(CacheLimits(maxSubscribers = 0)) { given ->
                val cache = given.cache
                awaitThat { cache.isSynced }
                val changes = cache.watch(after = null).toList()
                changes.single().shouldBeInstanceOf<Change.Cancelled>()
            }
        }
    }

    context("a cache that lost etcd") {
        test("syncs once etcd answers, after it could not reach it at first") {
            cached { given ->
                given.etcd.isBroken = true
                delay(100.milliseconds)
                given.cache.isSynced shouldBe false
                given.etcd.isBroken = false
                awaitThat { given.cache.isSynced }
            }
        }

        test("syncs again when the history its watch needs was compacted, and keeps its watches") {
            cached { given ->
                val cache = given.cache
                val roles = given.roles
                roles.put(named(FIRST))
                awaitThat { cache.isSynced && cache.names() == setOf(FIRST) }
                val watched = launch {
                    val open = cache.watch(after = null).takeWhile { change -> change !is Change.Cancelled }
                    val puts = open.mapNotNull { change -> change as? Change.Put }
                    val names = puts.map { put -> put.resource.metadata.name }
                    names.first { name -> name == SECOND } shouldBe SECOND
                }
                delay(50.milliseconds)
                val faults = given.memory.faults
                faults.delayWatch(LAG)
                roles.put(named(THIRD))
                val written = roles.stored(FOURTH)
                faults.compact(checkNotNull(written.metadata.resourceVersion))
                faults.breakStreams()
                faults.delayWatch(Duration.ZERO)
                awaitThat { cache.resyncs >= 1 }
                cache.names() shouldBe setOf(FIRST, THIRD, FOURTH)
                roles.put(named(SECOND))
                watched.join()
            }
        }
    }

    context("a cache that starts after the changes its watchers saw") {
        test("replays them to every watcher that resumes before it started, so none of a herd lists again") {
            cached { given ->
                awaitThat { given.cache.isSynced }
                val revisions = List(HERD) { index ->
                    val written = given.roles.stored("role-$index")
                    checkNotNull(written.metadata.resourceVersion)
                }
                given.restarted { cache ->
                    awaitThat { cache.isSynced }
                    val resumed = revisions.dropLast(1).map { after -> cache.watch(after).first() }
                    resumed.count { change -> change is Change.Cancelled } shouldBe 0
                    val names = resumed.map { change -> (change as Change.Put).resource.metadata.name }
                    names shouldBe List(HERD - 1) { index -> "role-${index + 1}" }
                }
            }
        }

        test("cancels a watcher that resumes before the history etcd still holds or the cache warms") {
            cached { given ->
                val stored = given.roles.stored(FIRST)
                val first = checkNotNull(stored.metadata.resourceVersion)
                given.roles.put(named(SECOND))
                given.roles.put(named(THIRD))
                given.restarted(CacheLimits(warmRevisions = 1L)) { cache ->
                    awaitThat { cache.isSynced }
                    val resumed = cache.watch(after = first)
                    resumed.first().shouldBeInstanceOf<Change.Cancelled>()
                }
                given.memory.faults.compact(given.memory.revision)
                given.restarted { cache ->
                    awaitThat { cache.isSynced }
                    val resumed = cache.watch(after = first)
                    resumed.first().shouldBeInstanceOf<Change.Cancelled>()
                }
            }
        }
    }

    context("the events of a cache") {
        test("tell when it synced and when it evicted a watcher that fell behind") {
            cached { given ->
                val events = mutableListOf<ControlPlaneEvent>()
                given.restarted(CacheLimits(subscriberBuffer = 1), report = { event -> events += event }) { cache ->
                    awaitThat { cache.isSynced }
                    val lagging = cache.watch(after = null)
                    val held = launch { lagging.collect { _ -> delay(LAG) } }
                    delay(50.milliseconds)
                    listOf(FIRST, SECOND, THIRD, FOURTH).forEach { name -> given.roles.put(named(name)) }
                    awaitThat { cache.evictions >= 1 }
                    held.cancel()
                }
                events.first().shouldBeInstanceOf<ControlPlaneEvent.CacheSynced>().kind shouldBe Kinds.roles.name.value
                events.any { event -> event is ControlPlaneEvent.WatcherEvicted } shouldBe true
            }
        }
    }

    context("the leases a cache holds") {
        test("are loaded with their keys and handed out only once the cache synced") {
            cached { given ->
                val lease = given.etcd.leases.grant(ttl = LAG * LEASE_FACTOR)
                given.roles.put(resource = named(FIRST), lease = lease.id)
                Cache(namespace = given.etcd, kind = Kinds.roles).storedOf(FIRST) shouldBe null
                given.restarted { cache ->
                    awaitThat { cache.isSynced }
                    cache.storedOf(FIRST)?.lease shouldBe lease.id
                    cache.storedOf(SECOND) shouldBe null
                }
            }
        }
    }
})
