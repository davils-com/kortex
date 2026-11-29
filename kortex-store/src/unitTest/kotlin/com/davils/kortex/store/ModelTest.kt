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

import com.davils.kortex.store.fixture.bytesOf
import com.davils.kortex.store.fixture.keyOf
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldNotContain
import kotlinx.io.bytestring.ByteString
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val SECRET: String = "secret"

private val first: Key = keyOf("a")
private val second: Key = keyOf("b")
private val revision: Revision = Revision(2L)
private val lease: LeaseId = LeaseId(3L)
private val stored: KeyValue = KeyValue(
    key = first,
    value = bytesOf(SECRET),
    createRevision = revision,
    modRevision = revision,
    version = 1L,
    lease = null,
)
private val other: KeyValue = KeyValue(
    key = first,
    value = bytesOf(SECRET),
    createRevision = revision,
    modRevision = revision,
    version = 2L,
    lease = lease,
)

private val ttl: Duration = 2.seconds
private val remaining: Duration = 1.seconds
private val fourth: LeaseId = LeaseId(4L)

private fun status(watchers: Int): StoreStatus = StoreStatus(
    revision = revision,
    compacted = Revision.NONE,
    usedBytes = 1L,
    quotaBytes = 2L,
    keys = 1L,
    leases = 1,
    watchers = watchers,
)

private fun leaseOf(keys: Int): Lease = Lease(id = lease, ttl = ttl, remaining = remaining, keys = keys)

private fun <T : Any> T.shouldBeAValue(same: T, different: T) {
    this shouldBe same
    hashCode() shouldBe same.hashCode()
    this shouldNotBe different
    equals(SECRET) shouldBe false
    toString() shouldNotContain SECRET
}

class ModelTest : FunSpec({
    context("a key") {
        test("is ordered, shows only its size and refuses what does not fit") {
            first.shouldBeAValue(same = keyOf("a"), different = second)
            first.toString() shouldBe "Key(1 bytes)"
            Key.ofOrNull(ByteString()) shouldBe null
            Key.ofOrNull(ByteString(ByteArray(Limits.MAX_KEY_BYTES + 1))) shouldBe null
            val largest = checkNotNull(Key.ofOrNull(ByteString(ByteArray(Limits.MAX_KEY_BYTES))))
            largest.bytes.size shouldBe Limits.MAX_KEY_BYTES
            shouldThrow<IllegalArgumentException> { Key.of("") }
        }
    }

    context("a revision and a lease") {
        test("are never negative and leases are positive") {
            revision.shouldBeAValue(same = Revision(2L), different = Revision.FIRST)
            (Revision.NONE < Revision.FIRST) shouldBe true
            revision.toString() shouldBe "Revision(2)"
            shouldThrow<IllegalArgumentException> { Revision(-1L) }
            lease.toString() shouldBe "LeaseId(3)"
            shouldThrow<IllegalArgumentException> { LeaseId(0L) }
        }
    }

    context("a range of keys") {
        test("equals another of the same keys and needs an end after its start") {
            KeyRange.Single(first).shouldBeAValue(same = KeyRange.Single(first), different = KeyRange.Single(second))
            KeyRange.Prefix(first).shouldBeAValue(same = KeyRange.Prefix(first), different = KeyRange.Prefix(second))
            KeyRange.From(first).shouldBeAValue(same = KeyRange.From(first), different = KeyRange.From(second))
            val between = KeyRange.Between(start = first, end = second)
            between.shouldBeAValue(
                same = KeyRange.Between(start = first, end = second),
                different = KeyRange.Between(start = first, end = keyOf("c")),
            )
            KeyRange.All.toString() shouldBe "All"
            shouldThrow<IllegalArgumentException> { KeyRange.Between(start = second, end = first) }
        }
    }

    context("a key-value pair") {
        test("shows neither its key nor its value") {
            val same = KeyValue(
                key = first,
                value = bytesOf(SECRET),
                createRevision = revision,
                modRevision = revision,
                version = 1L,
                lease = null,
            )
            stored.shouldBeAValue(same = same, different = other)
            stored.toString() shouldBe "KeyValue(Key(1 bytes), modRevision=2, version=1)"
        }
    }

    context("a comparison") {
        test("equals another of the same key, comparison and target") {
            val value = Compare.Value(key = first, comparison = Comparison.Equal, value = bytesOf(SECRET))
            value.shouldBeAValue(
                same = Compare.Value(key = first, comparison = Comparison.Equal, value = bytesOf(SECRET)),
                different = Compare.Value(key = first, comparison = Comparison.Less, value = bytesOf(SECRET)),
            )
            val version = Compare.Version(key = first, comparison = Comparison.Equal, version = 1L)
            version.shouldBeAValue(
                same = Compare.Version(key = first, comparison = Comparison.Equal, version = 1L),
                different = Compare.Version(key = first, comparison = Comparison.Equal, version = 2L),
            )
            val created = Compare.CreateRevision(key = first, comparison = Comparison.Greater, revision = revision)
            created.shouldBeAValue(
                same = Compare.CreateRevision(key = first, comparison = Comparison.Greater, revision = revision),
                different = Compare.CreateRevision(key = second, comparison = Comparison.Greater, revision = revision),
            )
            val modified = Compare.ModRevision(key = first, comparison = Comparison.NotEqual, revision = revision)
            modified.shouldBeAValue(
                same = Compare.ModRevision(key = first, comparison = Comparison.NotEqual, revision = revision),
                different = Compare.ModRevision(
                    key = first,
                    comparison = Comparison.NotEqual,
                    revision = Revision.FIRST,
                ),
            )
            val leased = Compare.Lease(key = first, comparison = Comparison.Equal, lease = lease)
            leased.shouldBeAValue(
                same = Compare.Lease(key = first, comparison = Comparison.Equal, lease = lease),
                different = Compare.Lease(key = first, comparison = Comparison.Equal, lease = null),
            )
        }
    }

    context("an operation") {
        test("equals another that does the same and refuses what does not fit") {
            val range = Operation.Range(KeyRange.All)
            range.shouldBeAValue(
                same = Operation.Range(KeyRange.All),
                different = Operation.Range(KeyRange.All, limit = 1),
            )
            val put = Operation.Put(key = first, value = bytesOf(SECRET))
            put.shouldBeAValue(
                same = Operation.Put(key = first, value = bytesOf(SECRET)),
                different = Operation.Put(key = first, value = bytesOf(SECRET), lease = lease),
            )
            val delete = Operation.Delete(KeyRange.All)
            delete.shouldBeAValue(
                same = Operation.Delete(KeyRange.All),
                different = Operation.Delete(range = KeyRange.All, isPreviousReturned = true),
            )
            shouldThrow<IllegalArgumentException> { Operation.Range(KeyRange.All, limit = 0) }
            shouldThrow<IllegalArgumentException> { Operation.Range(KeyRange.All, limit = Limits.MAX_RANGE_LIMIT + 1) }
            val tooLarge = ByteString(ByteArray(Limits.MAX_VALUE_BYTES + 1))
            shouldThrow<IllegalArgumentException> { Operation.Put(key = first, value = tooLarge) }
            val largest = Operation.Put(key = first, value = ByteString(ByteArray(Limits.MAX_VALUE_BYTES)))
            largest.value.size shouldBe Limits.MAX_VALUE_BYTES
        }
    }

    context("a result") {
        test("equals another of the same outcome") {
            val range = OperationResult.Range(revision = revision, values = listOf(stored), count = 1L, isMore = false)
            range.shouldBeAValue(
                same = OperationResult.Range(revision = revision, values = listOf(stored), count = 1L, isMore = false),
                different = OperationResult.Range(
                    revision = revision,
                    values = emptyList(),
                    count = 1L,
                    isMore = false,
                ),
            )
            val put = OperationResult.Put(revision = revision, previous = stored)
            put.shouldBeAValue(
                same = OperationResult.Put(revision = revision, previous = stored),
                different = OperationResult.Put(revision = revision, previous = null),
            )
            val delete = OperationResult.Delete(revision = revision, deleted = 1L, previous = emptyList())
            delete.shouldBeAValue(
                same = OperationResult.Delete(revision = revision, deleted = 1L, previous = emptyList()),
                different = OperationResult.Delete(revision = revision, deleted = 2L, previous = emptyList()),
            )
            val txn = TxnResult(revision = revision, isSucceeded = true, results = listOf(range))
            txn.shouldBeAValue(
                same = TxnResult(revision = revision, isSucceeded = true, results = listOf(range)),
                different = TxnResult(revision = revision, isSucceeded = false, results = listOf(range)),
            )
        }
    }

    context("a transaction") {
        test("equals another of the same branches and refuses one that is too long") {
            val compares = listOf(Compare.Version(key = first, comparison = Comparison.Equal, version = 0L))
            val deletes = listOf(Operation.Delete(KeyRange.All))
            val txn = Txn(compares = compares, success = deletes)
            txn.shouldBeAValue(
                same = Txn(compares = compares, success = deletes),
                different = Txn(compares = emptyList(), success = emptyList()),
            )
            val many = List(Limits.MAX_TXN_OPERATIONS + 1) { Operation.Delete(KeyRange.All) }
            shouldThrow<IllegalArgumentException> {
                Txn(compares = emptyList(), success = emptyList(), failure = many)
            }
            Txn(compares = emptyList(), success = many.drop(1)).success.size shouldBe Limits.MAX_TXN_OPERATIONS
        }
    }

    context("a watch event") {
        test("equals another of the same change") {
            val put = WatchEvent.Put(value = stored, previous = null)
            put.shouldBeAValue(
                same = WatchEvent.Put(value = stored, previous = null),
                different = WatchEvent.Put(value = stored, previous = other),
            )
            val delete = WatchEvent.Delete(key = first, revision = revision, previous = null)
            delete.shouldBeAValue(
                same = WatchEvent.Delete(key = first, revision = revision, previous = null),
                different = WatchEvent.Delete(key = second, revision = revision, previous = null),
            )
            val cancelled = WatchEvent.Cancelled(StoreFailure.Closed)
            cancelled.shouldBeAValue(
                same = WatchEvent.Cancelled(StoreFailure.Closed),
                different = WatchEvent.Cancelled(StoreFailure.WatchOverflowed),
            )
        }
    }

    context("a lease and the status") {
        test("equal another of the same state") {
            leaseOf(keys = 0).shouldBeAValue(same = leaseOf(keys = 0), different = leaseOf(keys = 1))
            status(watchers = 1).shouldBeAValue(same = status(watchers = 1), different = status(watchers = 2))
        }
    }

    context("a failure") {
        test("equals another of the same cause and names it") {
            val compacted = StoreFailure.Compacted(revision)
            compacted.shouldBeAValue(
                same = StoreFailure.Compacted(revision),
                different = StoreFailure.Compacted(Revision.FIRST),
            )
            val future = StoreFailure.FutureRevision(revision)
            future.shouldBeAValue(
                same = StoreFailure.FutureRevision(revision),
                different = StoreFailure.FutureRevision(Revision.FIRST),
            )
            val missing = StoreFailure.LeaseNotFound(lease)
            missing.shouldBeAValue(
                same = StoreFailure.LeaseNotFound(lease),
                different = StoreFailure.LeaseNotFound(fourth),
            )
            val leases = StoreFailure.TooManyLeases(1)
            leases.shouldBeAValue(same = StoreFailure.TooManyLeases(1), different = StoreFailure.TooManyLeases(2))
            val watchers = StoreFailure.TooManyWatchers(1)
            watchers.shouldBeAValue(same = StoreFailure.TooManyWatchers(1), different = StoreFailure.TooManyWatchers(2))
            val quota = StoreFailure.QuotaExceeded(used = 1L, quota = 2L)
            quota.shouldBeAValue(
                same = StoreFailure.QuotaExceeded(used = 1L, quota = 2L),
                different = StoreFailure.QuotaExceeded(used = 2L, quota = 2L),
            )
            val large = StoreFailure.TooLarge(1L)
            large.shouldBeAValue(same = StoreFailure.TooLarge(1L), different = StoreFailure.TooLarge(2L))
            val named = listOf(
                StoreFailure.DuplicateKey,
                StoreFailure.InvalidTtl,
                StoreFailure.PermissionDenied,
                StoreFailure.WatchOverflowed,
                StoreFailure.Closed,
                StoreFailure.Unavailable,
                StoreFailure.Indeterminate,
            )
            named.map { failure -> failure.toString() } shouldBe
                listOf(
                    "DuplicateKey",
                    "InvalidTtl",
                    "PermissionDenied",
                    "WatchOverflowed",
                    "Closed",
                    "Unavailable",
                    "Indeterminate",
                )
        }
    }
})
