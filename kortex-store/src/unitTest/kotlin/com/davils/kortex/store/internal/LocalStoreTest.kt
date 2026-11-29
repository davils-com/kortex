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

package com.davils.kortex.store.internal

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.random.Entropy
import com.davils.kortex.store.KeyRange
import com.davils.kortex.store.LeaseId
import com.davils.kortex.store.Operation
import com.davils.kortex.store.Revision
import com.davils.kortex.store.StoreBuilder
import com.davils.kortex.store.StoreFailure
import com.davils.kortex.store.Txn
import com.davils.kortex.store.WatchEvent
import com.davils.kortex.store.fixture.bytesOf
import com.davils.kortex.store.fixture.keyOf
import com.davils.kortex.store.fixture.storeOf
import com.davils.kortex.store.fixture.value
import com.davils.kortex.store.get
import com.davils.kortex.store.put
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.yield
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

private const val RETENTION: Long = 2L
private const val WRITES: Int = 5
private const val EVENTS: Int = 3

private val ttl: Duration = 10.seconds
private val shortly: Duration = 5.seconds
private val partly: Duration = 6.seconds
private val left: Duration = 4.seconds
private val second: Revision = Revision(2L)
private val third: Revision = Revision(3L)
private val fourth: Revision = Revision(4L)
private val fifth: Revision = Revision(5L)
private val sixth: Revision = Revision(6L)

private suspend fun LocalStore.watched(range: KeyRange, start: Revision? = null, count: Int = 1): List<WatchEvent> {
    val events = watch(range = range, startRevision = start, isPreviousReturned = true)
    return events.take(count).toList()
}

private suspend fun LocalStore.watchedWithout(start: Revision): List<WatchEvent> {
    val events = watch(range = KeyRange.All, startRevision = start, isPreviousReturned = false)
    return events.take(1).toList()
}

private suspend fun LocalStore.awaitWatchers(count: Int) {
    while (status().value().watchers != count) yield()
}

class LocalStoreTest : FunSpec({
    context("a watch") {
        test("sees the history from its start revision and then every new change of its range") {
            val store = storeOf()
            store.put(keyOf("a/1"), bytesOf("1")).value()
            store.put(keyOf("b/1"), bytesOf("1")).value()
            coroutineScope {
                val events = async { store.watched(KeyRange.Prefix(keyOf("a/")), start = second, count = EVENTS) }
                store.awaitWatchers(1)
                store.put(keyOf("a/1"), bytesOf("2")).value()
                store.delete(Operation.Delete(KeyRange.Single(keyOf("a/1")))).value()
                val seen = events.await()
                seen[0].shouldBeInstanceOf<WatchEvent.Put>().previous shouldBe null
                seen[1].shouldBeInstanceOf<WatchEvent.Put>().previous?.value shouldBe bytesOf("1")
                seen[2].shouldBeInstanceOf<WatchEvent.Delete>().revision shouldBe fifth
            }
            store.awaitWatchers(0)
        }

        test("from a revision to come sees only the changes from it and leaves out what was replaced") {
            val store = storeOf()
            coroutineScope {
                val events = async { store.watchedWithout(third) }
                store.awaitWatchers(1)
                store.put(keyOf("a"), bytesOf("1")).value()
                store.put(keyOf("a"), bytesOf("2")).value()
                val seen = events.await().single()
                seen.shouldBeInstanceOf<WatchEvent.Put>().previous shouldBe null
            }
        }

        test("without a start revision sees only the changes after it opened") {
            val store = storeOf()
            store.put(keyOf("a"), bytesOf("1")).value()
            coroutineScope {
                val events = async { store.watched(KeyRange.All) }
                store.awaitWatchers(1)
                store.put(keyOf("b"), bytesOf("1")).value()
                val seen = events.await().single()
                seen.shouldBeInstanceOf<WatchEvent.Put>()
                seen.value.key shouldBe keyOf("b")
            }
        }

        test("that falls behind its buffer is ended after what it already received") {
            val store = storeOf { watchBuffer = 1 }
            val gate = CompletableDeferred<Unit>()
            coroutineScope {
                val events = async {
                    val seen = mutableListOf<WatchEvent>()
                    store.watch(KeyRange.All).collect { event ->
                        seen += event
                        gate.await()
                    }
                    seen
                }
                store.awaitWatchers(1)
                repeat(WRITES) { index -> store.put(keyOf("k$index"), bytesOf("v")).value() }
                gate.complete(Unit)
                val seen = events.await()
                seen.last() shouldBe WatchEvent.Cancelled(StoreFailure.WatchOverflowed)
                (seen.size < WRITES + 1) shouldBe true
            }
        }

        test("is refused beyond the most watches, before the compaction and once the store closed") {
            val store = storeOf {
                maxWatchers = 1
                retention = 1L
            }
            coroutineScope {
                val first = async { store.watched(KeyRange.All) }
                store.awaitWatchers(1)
                store.watched(KeyRange.All) shouldBe listOf(WatchEvent.Cancelled(StoreFailure.TooManyWatchers(1)))
                store.put(keyOf("a"), bytesOf("1")).value()
                first.await()
            }
            store.put(keyOf("a"), bytesOf("2")).value()
            store.watch(KeyRange.All, second).toList() shouldBe
                listOf(WatchEvent.Cancelled(StoreFailure.Compacted(second)))
            coroutineScope {
                val open = async { store.watch(KeyRange.All).toList() }
                store.awaitWatchers(1)
                store.close()
                open.await() shouldBe listOf(WatchEvent.Cancelled(StoreFailure.Closed))
            }
            store.watch(KeyRange.All).toList() shouldBe listOf(WatchEvent.Cancelled(StoreFailure.Closed))
        }
    }

    context("a lease") {
        test("is granted, kept alive and ends with its keys when its time passes") {
            val time = TestTimeSource()
            val store = storeOf(time = time)
            val lease = store.grant(ttl).value()
            lease.remaining shouldBe ttl
            store.put(keyOf("a"), bytesOf("1"), lease.id).value()
            time += partly
            store.lease(lease.id).value().remaining shouldBe left
            store.keepAlive(lease.id).value().remaining shouldBe ttl
            time += partly
            store.expire() shouldBe 0
            time += shortly
            store.expire() shouldBe 1
            store.get(keyOf("a")) shouldBe Outcome.Success(null)
            store.lease(lease.id).failureOrNull() shouldBe StoreFailure.LeaseNotFound(lease.id)
            store.keepAlive(lease.id).failureOrNull() shouldBe StoreFailure.LeaseNotFound(lease.id)
        }

        test("is revoked with its keys at one revision") {
            val store = storeOf()
            val lease = store.grant(ttl).value()
            store.put(keyOf("a"), bytesOf("1"), lease.id).value()
            store.put(keyOf("b"), bytesOf("1"), lease.id).value()
            store.revoke(lease.id).value() shouldBe fourth
            store.status().value().keys shouldBe 0L
            store.revoke(lease.id).failureOrNull() shouldBe StoreFailure.LeaseNotFound(lease.id)
            val other = LeaseId(lease.id.value + 1)
            store.lease(other).failureOrNull() shouldBe StoreFailure.LeaseNotFound(other)
        }

        test("refuses a time to live out of its range and more leases than it may hold") {
            val store = storeOf { maxLeases = 1 }
            store.grant(500.milliseconds).failureOrNull() shouldBe StoreFailure.InvalidTtl
            store.grant(2.days).failureOrNull() shouldBe StoreFailure.InvalidTtl
            store.grant(ttl).value()
            store.grant(ttl).failureOrNull() shouldBe StoreFailure.TooManyLeases(1)
        }

        test("draws a new identity when the randomness repeats one and fails when it only repeats") {
            val store = storeOf(entropy = Entropy { 1L })
            store.grant(ttl).value().id shouldBe LeaseId(1L)
            shouldThrow<IllegalStateException> { store.grant(ttl) }
        }
    }

    context("the store") {
        test("compacts its history by itself once twice its retention passed") {
            val store = storeOf { retention = RETENTION }
            repeat(WRITES) { index -> store.put(keyOf("a"), bytesOf("$index")).value() }
            val status = store.status().value()
            status.compacted shouldBe fourth
            status.revision shouldBe sixth
            status.keys shouldBe 1L
            status.quotaBytes shouldBe StoreBuilder.DEFAULT_QUOTA_BYTES
        }

        test("runs a transaction and refuses every call once it closed") {
            val store = storeOf()
            store.txn(Txn(compares = emptyList(), success = listOf(Operation.Range(KeyRange.All)))).value()
            store.close()
            store.isOpen shouldBe false
            store.range(Operation.Range(KeyRange.All)).failureOrNull() shouldBe StoreFailure.Closed
            store.put(keyOf("a"), bytesOf("1")).failureOrNull() shouldBe StoreFailure.Closed
            store.grant(ttl).failureOrNull() shouldBe StoreFailure.Closed
            store.status().failureOrNull() shouldBe StoreFailure.Closed
            store.expire() shouldBe 0
        }
    }
})
