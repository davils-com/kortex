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

package com.davils.kortex.store.internal.replication

import com.davils.kore.core.outcome.failureOrNull
import com.davils.kortex.raft.LogIndex
import com.davils.kortex.raft.RaftBuilder
import com.davils.kortex.store.KeyRange
import com.davils.kortex.store.Limits
import com.davils.kortex.store.Operation
import com.davils.kortex.store.Revision
import com.davils.kortex.store.StoreFailure
import com.davils.kortex.store.Txn
import com.davils.kortex.store.WatchEvent
import com.davils.kortex.store.fixture.bytesOf
import com.davils.kortex.store.fixture.keyOf
import com.davils.kortex.store.fixture.storeOf
import com.davils.kortex.store.fixture.value
import com.davils.kortex.store.internal.replication.fixture.Ring
import com.davils.kortex.store.internal.replication.fixture.Workload
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.io.bytestring.ByteString
import kotlin.time.Duration.Companion.seconds

private const val WRITES: Int = 5
private const val ROUNDS: Int = 60
private const val SEEDS: Int = 20
private const val COMPACT_EVERY: Int = 9
private const val KEY: String = "a"
private const val WATCHED: Int = 2

private val ttl = 5.seconds
private val almost = 4.seconds
private val past = 6.seconds
private val all = Operation.Range(KeyRange.All, limit = Limits.MAX_RANGE_LIMIT)

private fun TestScope.ring(size: Int = 3, snapshotEvery: Long = RaftBuilder.MAX_SNAPSHOT_EVERY): Ring = Ring(
    scope = backgroundScope,
    dispatcher = StandardTestDispatcher(testScheduler),
    time = testScheduler.timeSource,
    size = size,
    snapshotEvery = snapshotEvery,
)

private fun putOf(key: String, value: String): Operation.Put = Operation.Put(keyOf(key), bytesOf(value))

private fun rangeOf(key: String): Operation.Range = Operation.Range(KeyRange.Single(keyOf(key)))

private suspend fun ReplicatedStore.valueOf(key: String): String? {
    val found = range(rangeOf(key)).value()
    val value = found.values.singleOrNull() ?: return null
    return value.value.toByteArray().decodeToString()
}

@OptIn(ExperimentalCoroutinesApi::class)
class ReplicatedStoreTest : FunSpec({
    context("a replicated store") {
        test("keeps one history on every member, written through any of them") {
            runTest {
                val ring = ring()
                ring.startAll()
                val leader = ring.stores.getValue(ring.leader())
                val (follower, other) = ring.followers().map(ring.stores::getValue)
                follower.put(putOf(key = KEY, value = "1")).value()
                listOf(leader, follower, other).map { store -> store.valueOf(KEY) } shouldBe listOf("1", "1", "1")
                val txn = Txn(compares = emptyList(), success = listOf(putOf(key = "b", value = "2"), rangeOf(KEY)))
                other.txn(txn).value().isSucceeded shouldBe true
                leader.delete(Operation.Delete(KeyRange.Single(keyOf(KEY)))).value().deleted shouldBe 1L
                follower.compact(Revision(2L)).value() shouldBe Revision(2L)
                val revisions = listOf(leader, follower, other).map { store -> store.status().value().revision }
                revisions.distinct().size shouldBe 1
                other.valueOf(KEY) shouldBe null
            }
        }

        test("serves its watches on every member from the writes it applied") {
            runTest {
                val ring = ring()
                ring.startAll()
                val leader = ring.stores.getValue(ring.leader())
                val follower = ring.stores.getValue(ring.followers().first())
                val events = follower.watch(
                    range = KeyRange.Prefix(keyOf("w")),
                    startRevision = null,
                    isPreviousReturned = false,
                )
                val watched = async { events.take(WATCHED).toList() }
                delay(Ring.TICK)
                leader.put(putOf(key = "w1", value = "1")).value()
                leader.put(putOf(key = "w2", value = "2")).value()
                val keys = watched.await().map { event -> event.shouldBeInstanceOf<WatchEvent.Put>().value.key }
                keys shouldBe listOf(keyOf("w1"), keyOf("w2"))
            }
        }

        test("grants, renews and revokes leases through the log, and only its leader ends them") {
            runTest {
                val ring = ring()
                ring.startAll()
                val leading = ring.leader()
                val follower = ring.stores.getValue(ring.followers().first())
                val lease = follower.grant(ttl).value()
                follower.put(Operation.Put(keyOf("l"), bytesOf("1"), lease = lease.id)).value()
                follower.keepAlive(lease.id).value().ttl shouldBe ttl
                follower.lease(lease.id).value().keys shouldBe 1
                follower.ownerOf(lease.id) shouldBe null
                follower.grant(0.seconds).failureOrNull() shouldBe StoreFailure.InvalidTtl
                ring.stores.values.forEach { store -> store.expire() shouldBe 0 }
                delay(past)
                follower.expire() shouldBe 0
                ring.stores.getValue(leading).expire() shouldBe 1
                follower.valueOf("l") shouldBe null
                follower.revoke(lease.id).failureOrNull() shouldBe StoreFailure.LeaseNotFound(lease.id)
                follower.keepAlive(lease.id).failureOrNull() shouldBe StoreFailure.LeaseNotFound(lease.id)
            }
        }

        test("gives every lease its whole time to live again under a new leader") {
            runTest {
                val ring = ring()
                ring.startAll()
                val first = ring.leader()
                val leading = ring.stores.getValue(first)
                val lease = leading.grant(ttl).value()
                ring.stores.values.forEach { store -> store.expire() }
                delay(almost)
                ring.cut += first
                val next = ring.stores.getValue(ring.leader())
                next.expire() shouldBe 0
                delay(almost)
                next.expire() shouldBe 0
                delay(almost)
                next.expire() shouldBe 1
                next.lease(lease.id).failureOrNull() shouldBe StoreFailure.LeaseNotFound(lease.id)
            }
        }

        test("brings a member that fell behind the compaction up to date with a snapshot and ends its watches") {
            runTest {
                val ring = ring(snapshotEvery = 1L)
                ring.startAll()
                val leading = ring.leader()
                val lagging = ring.followers().last()
                val behind = ring.stores.getValue(lagging)
                val events = behind.watch(range = KeyRange.All, startRevision = null, isPreviousReturned = false)
                val watched = async { events.first() }
                delay(Ring.TICK)
                ring.cut += lagging
                val leader = ring.stores.getValue(leading)
                repeat(WRITES) { round -> leader.put(putOf(key = "s", value = "$round")).value() }
                ring.cut.clear()
                val leaderStatus = ring.nodes.getValue(leading).status
                val target = leaderStatus.value.applied
                val status = ring.nodes.getValue(lagging).status
                status.first { found -> found.applied >= target }
                behind.valueOf("s") shouldBe "${WRITES - 1}"
                val ended = watched.await().shouldBeInstanceOf<WatchEvent.Cancelled>()
                ended.failure.shouldBeInstanceOf<StoreFailure.Compacted>()
            }
        }

        test("refuses what its group cannot take, what does not fit, and everything once it is closed") {
            runTest {
                val ring = ring()
                val alone = ring.start(ring.ids.first())
                alone.put(putOf(key = KEY, value = "1")).failureOrNull() shouldBe StoreFailure.Unavailable
                alone.range(rangeOf(KEY)).failureOrNull() shouldBe StoreFailure.Unavailable
                ring.ids.drop(1).forEach { id -> ring.start(id) }
                val leader = ring.stores.getValue(ring.leader())
                val large = ByteString(ByteArray(Limits.MAX_VALUE_BYTES))
                val puts = listOf("x", "y", "z").map { key -> Operation.Put(keyOf(key), large) }
                val tooLarge = leader.txn(Txn(compares = emptyList(), success = puts)).failureOrNull()
                tooLarge.shouldBeInstanceOf<StoreFailure.TooLarge>()
                val follower = ring.stores.getValue(ring.followers().first())
                ring.cut += ring.leader()
                follower.put(putOf(key = KEY, value = "1")).failureOrNull() shouldBe StoreFailure.Indeterminate
                follower.close()
                follower.isOpen shouldBe false
                follower.put(putOf(key = KEY, value = "2")).failureOrNull() shouldBe StoreFailure.Closed
                follower.status().failureOrNull() shouldBe StoreFailure.Closed
            }
        }

        test("ignores a command it cannot read and needs its store before it applies anything") {
            runTest {
                val ring = ring(size = 1)
                val store = ring.start(ring.ids.first())
                ring.leader()
                val before = store.status().value().revision
                val replica = ring.replicas.getValue(ring.ids.first())
                replica.apply(LogIndex(1L), bytesOf("garbage")) shouldBe ByteString()
                store.status().value().revision shouldBe before
                ReplicationCodec.commandOf(bytesOf("garbage")) shouldBe null
                val unbound = Replica()
                shouldThrow<IllegalStateException> { unbound.snapshot() }
                shouldThrow<IllegalStateException> { unbound.restore(ByteString()) }
            }
        }

        test("answers every transaction as the store of a single service does, also after a snapshot") {
            repeat(SEEDS) { seed ->
                runTest {
                    val ring = ring(size = 1)
                    val replicated = ring.start(ring.ids.first())
                    ring.leader()
                    val local = storeOf()
                    val workload = Workload(seed.toLong())
                    repeat(ROUNDS) { round ->
                        val txn = workload.txn()
                        replicated.txn(txn) shouldBe local.txn(txn)
                        val revision = workload.revision()
                        if (round % COMPACT_EVERY == 0) replicated.compact(revision) shouldBe local.compact(revision)
                    }
                    val copy = ring(size = 1).start(ring.ids.first())
                    copy.restore(replicated.snapshot())
                    val history = local.status().value()
                    copy.status().value().revision shouldBe history.revision
                    replicated.range(all) shouldBe local.range(all)
                    val start = Revision(history.compacted.value + 1)
                    val replayed = copy.watch(range = KeyRange.All, startRevision = start, isPreviousReturned = true)
                    val expected = local.watch(range = KeyRange.All, startRevision = start, isPreviousReturned = true)
                    replayed.take(1).toList() shouldBe expected.take(1).toList()
                }
            }
        }
    }
})
