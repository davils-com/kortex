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

import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.store.Compare
import com.davils.kortex.store.Comparison
import com.davils.kortex.store.Key
import com.davils.kortex.store.KeyRange
import com.davils.kortex.store.KeyValue
import com.davils.kortex.store.LeaseId
import com.davils.kortex.store.Limits
import com.davils.kortex.store.Operation
import com.davils.kortex.store.OperationResult
import com.davils.kortex.store.Revision
import com.davils.kortex.store.StoreFailure
import com.davils.kortex.store.Txn
import com.davils.kortex.store.TxnResult
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.encodeToByteString
import kotlin.time.Duration.Companion.seconds

private const val QUOTA: Long = 1_048_576L
private const val LEASES: Int = 2
private const val SMALL_QUOTA: Long = 200L

private const val THREE: Long = 3L
private const val LARGE_QUOTA: Long = 16_777_216L
private const val LARGE_VALUES: Int = 9

private val lease: LeaseId = LeaseId(7L)
private val second: Revision = Revision(2L)
private val third: Revision = Revision(3L)
private val fourth: Revision = Revision(4L)
private val fifth: Revision = Revision(5L)
private val later: Revision = Revision(9L)

private fun mvccOf(quota: Long = QUOTA): Mvcc = Mvcc(quotaBytes = quota, maxLeases = LEASES)

private fun bytesOf(text: String): ByteString = text.encodeToByteString()

private fun putOf(key: String, value: String, lease: LeaseId? = null): Operation.Put =
    Operation.Put(key = Key.of(key), value = bytesOf(value), lease = lease, isPreviousReturned = true)

private fun Mvcc.write(vararg operations: Operation): TxnResult =
    checkNotNull(txn(Txn(compares = emptyList(), success = operations.toList())).getOrNull())

private fun Mvcc.valuesOf(range: KeyRange, revision: Revision? = null): List<KeyValue> {
    val found = checkNotNull(range(Operation.Range(range, revision = revision)).getOrNull())
    return found.values
}

private fun Mvcc.textOf(key: String): String? {
    val found = valuesOf(KeyRange.Single(Key.of(key))).firstOrNull()
    val bytes = found?.value ?: return null
    return bytes.toByteArray().decodeToString()
}

class MvccTest : FunSpec({
    context("a write") {
        test("makes a new revision and counts the versions of a key") {
            val mvcc = mvccOf()
            mvcc.revision shouldBe Revision.FIRST
            mvcc.write(putOf(key = "a", value = "1")).revision shouldBe second
            val rewritten = mvcc.write(putOf(key = "a", value = "2"))
            val result = rewritten.results.single().shouldBeInstanceOf<OperationResult.Put>()
            val replaced = result.previous
            checkNotNull(replaced).version shouldBe 1L
            val current = mvcc.valuesOf(KeyRange.Single(Key.of("a"))).single()
            current.version shouldBe 2L
            current.createRevision shouldBe second
            current.modRevision shouldBe third
            mvcc.liveKeys shouldBe 1L
        }

        test("keeps the history for reads at an older revision") {
            val mvcc = mvccOf()
            mvcc.write(putOf(key = "a", value = "1"))
            mvcc.write(putOf(key = "a", value = "2"))
            mvcc.write(Operation.Delete(KeyRange.Single(Key.of("a")), isPreviousReturned = true))
            mvcc.textOf("a") shouldBe null
            mvcc.valuesOf(KeyRange.All, second).single().value shouldBe bytesOf("1")
            mvcc.valuesOf(KeyRange.All, third).single().value shouldBe bytesOf("2")
            mvcc.valuesOf(KeyRange.All, Revision.FIRST).shouldBeEmpty()
            mvcc.liveKeys shouldBe 0L
        }

        test("that deletes nothing makes no revision") {
            val mvcc = mvccOf()
            val result = mvcc.write(Operation.Delete(KeyRange.Prefix(Key.of("x"))))
            result.revision shouldBe Revision.FIRST
            result.results
                .single()
                .shouldBeInstanceOf<OperationResult.Delete>()
                .deleted shouldBe 0L
        }

        test("refuses a key written twice and a key it also deletes") {
            val mvcc = mvccOf()
            val twice = Txn(
                compares = emptyList(),
                success = listOf(putOf(key = "a", value = "1"), putOf(key = "a", value = "2")),
            )
            mvcc.txn(twice).failureOrNull() shouldBe StoreFailure.DuplicateKey
            val deleted = Txn(
                compares = emptyList(),
                success = listOf(putOf(key = "ab", value = "1"), Operation.Delete(KeyRange.Prefix(Key.of("a")))),
            )
            mvcc.txn(deleted).failureOrNull() shouldBe StoreFailure.DuplicateKey
            mvcc.revision shouldBe Revision.FIRST
        }

        test("refuses an unknown lease and a write past the quota, and lets deletes pass") {
            val mvcc = mvccOf(quota = SMALL_QUOTA)
            val leased = Txn(compares = emptyList(), success = listOf(putOf(key = "a", value = "1", lease = lease)))
            mvcc.txn(leased).failureOrNull() shouldBe StoreFailure.LeaseNotFound(lease)
            mvcc.write(putOf(key = "a", value = "1"))
            val large = Txn(
                compares = emptyList(),
                success = listOf(putOf(key = "b", value = "x".repeat(SMALL_QUOTA.toInt()))),
            )
            val refused = mvcc.txn(large).failureOrNull()
            refused
                .shouldBeInstanceOf<StoreFailure.QuotaExceeded>()
                .quota shouldBe SMALL_QUOTA
            mvcc.write(Operation.Delete(KeyRange.All)).revision shouldBe third
        }
    }

    context("a range") {
        test("returns the keys in order, within its limit, and tells whether there is more") {
            val mvcc = mvccOf()
            mvcc.write(putOf(key = "c", value = "3"), putOf(key = "a", value = "1"), putOf(key = "b", value = "2"))
            val found = checkNotNull(mvcc.range(Operation.Range(KeyRange.All, limit = 2)).getOrNull())
            found.values.map { value -> value.key } shouldBe listOf(Key.of("a"), Key.of("b"))
            found.count shouldBe THREE
            found.isMore shouldBe true
            val keys = checkNotNull(mvcc.range(Operation.Range(KeyRange.All, isKeysOnly = true)).getOrNull())
            keys.values.all { value -> value.value.size == 0 } shouldBe true
            keys.isMore shouldBe false
            val counted = checkNotNull(mvcc.range(Operation.Range(KeyRange.All, isCountOnly = true)).getOrNull())
            counted.values.shouldBeEmpty()
            counted.count shouldBe THREE
        }

        test("refuses a revision it does not have yet") {
            val mvcc = mvccOf()
            mvcc.range(Operation.Range(KeyRange.All, revision = second)).failureOrNull() shouldBe
                StoreFailure.FutureRevision(Revision.FIRST)
        }

        test("inside a transaction sees what an operation before it wrote") {
            val mvcc = mvccOf()
            val result = mvcc.write(putOf(key = "a", value = "1"), Operation.Range(KeyRange.All))
            val seen = result.results.last().shouldBeInstanceOf<OperationResult.Range>()
            seen.values.single().value shouldBe bytesOf("1")
            seen.revision shouldBe second
            val stale = Txn(compares = emptyList(), success = listOf(Operation.Range(KeyRange.All, revision = later)))
            mvcc.txn(stale).failureOrNull() shouldBe StoreFailure.FutureRevision(second)
        }
    }

    context("a transaction") {
        test("runs its success when every comparison holds and its failure otherwise") {
            val mvcc = mvccOf()
            mvcc.write(putOf(key = "a", value = "1"))
            val key = Key.of("a")
            val holding = listOf(
                Compare.Value(key, Comparison.Equal, bytesOf("1")),
                Compare.Version(key, Comparison.Greater, 0L),
                Compare.CreateRevision(key, Comparison.Equal, second),
                Compare.ModRevision(key, Comparison.Less, third),
                Compare.Lease(key, Comparison.Equal, null),
                Compare.Value(key, Comparison.NotEqual, bytesOf("2")),
            )
            val succeeded = mvcc.txn(
                Txn(
                    compares = holding,
                    success = listOf(putOf(key = "b", value = "ok")),
                    listOf(putOf(key = "c", value = "no")),
                ),
            )
            checkNotNull(succeeded.getOrNull()).isSucceeded shouldBe true
            mvcc.textOf("b") shouldBe "ok"
            val missing = listOf(Compare.Value(Key.of("missing"), Comparison.NotEqual, bytesOf("x")))
            val failed = mvcc.txn(
                Txn(
                    compares = missing,
                    success = listOf(putOf(key = "d", value = "ok")),
                    listOf(putOf(key = "c", value = "no")),
                ),
            )
            checkNotNull(failed.getOrNull()).isSucceeded shouldBe false
            mvcc.textOf("c") shouldBe "no"
            mvcc.textOf("d") shouldBe null
        }
    }

    context("a comparison of a key that does not exist") {
        test("sees version 0, no revisions and no lease, and never holds on the value") {
            val mvcc = mvccOf()
            val missing = Key.of("missing")
            val holding = listOf(
                Compare.Version(missing, Comparison.Equal, 0L),
                Compare.CreateRevision(missing, Comparison.Equal, Revision.NONE),
                Compare.ModRevision(missing, Comparison.Less, Revision.FIRST),
                Compare.Lease(missing, Comparison.Less, lease),
            )
            checkNotNull(mvcc.txn(Txn(holding, emptyList())).getOrNull()).isSucceeded shouldBe true
            val value = listOf(Compare.Value(missing, Comparison.Equal, bytesOf("")))
            checkNotNull(mvcc.txn(Txn(value, emptyList())).getOrNull()).isSucceeded shouldBe false
            val greater = listOf(Compare.Version(missing, Comparison.Greater, 0L))
            checkNotNull(mvcc.txn(Txn(greater, emptyList())).getOrNull()).isSucceeded shouldBe false
        }
    }

    context("a large range") {
        test("stops before it returns more bytes than it may") {
            val mvcc = mvccOf(quota = LARGE_QUOTA)
            val value = "x".repeat(Limits.MAX_VALUE_BYTES)
            repeat(LARGE_VALUES) { index -> mvcc.write(putOf(key = "k$index", value = value)) }
            val found = checkNotNull(mvcc.range(Operation.Range(KeyRange.All)).getOrNull())
            (found.values.size < LARGE_VALUES) shouldBe true
            found.isMore shouldBe true
            found.count shouldBe LARGE_VALUES.toLong()
        }
    }

    context("the compaction") {
        test("drops the history before a revision and frees its bytes") {
            val mvcc = mvccOf()
            mvcc.write(putOf(key = "a", value = "1"))
            mvcc.write(putOf(key = "a", value = "2"))
            mvcc.write(putOf(key = "b", value = "1"))
            mvcc.write(Operation.Delete(KeyRange.Single(Key.of("b"))))
            val used = mvcc.usedBytes
            mvcc.compact(fifth).getOrNull() shouldBe fifth
            (mvcc.usedBytes < used) shouldBe true
            mvcc.compacted shouldBe fifth
            mvcc.valuesOf(KeyRange.All, fifth).single().value shouldBe bytesOf("2")
            mvcc.range(Operation.Range(KeyRange.All, revision = fourth)).failureOrNull() shouldBe
                StoreFailure.Compacted(fifth)
            mvcc.changesFrom(Revision.FIRST).shouldBeEmpty()
        }

        test("refuses a revision it already compacted or does not have yet") {
            val mvcc = mvccOf()
            mvcc.write(putOf(key = "a", value = "1"))
            mvcc.compact(third).failureOrNull() shouldBe StoreFailure.FutureRevision(second)
            mvcc.compact(second).getOrNull() shouldBe second
            mvcc.compact(second).failureOrNull() shouldBe StoreFailure.Compacted(second)
        }
    }

    context("a lease") {
        test("binds keys and deletes them when it is revoked") {
            val mvcc = mvccOf()
            mvcc.grant(id = lease, ttl = 10.seconds, owner = "orders").failureOrNull() shouldBe null
            mvcc.write(putOf(key = "a", value = "1", lease = lease), putOf(key = "b", value = "1", lease = lease))
            mvcc.write(putOf(key = "b", value = "2"))
            checkNotNull(mvcc.leaseOf(lease)).keys.size shouldBe 1
            mvcc.write(Operation.Delete(KeyRange.Single(Key.of("a"))))
            mvcc.write(putOf(key = "c", value = "1", lease = lease))
            mvcc.revoke(lease) shouldBe mvcc.revision
            mvcc.textOf("c") shouldBe null
            mvcc.textOf("b") shouldBe "2"
            mvcc.revoke(lease) shouldBe null
            mvcc.leaseCount shouldBe 0
        }

        test("is refused beyond the most leases") {
            val mvcc = mvccOf()
            mvcc.grant(id = LeaseId(1L), ttl = 1.seconds, owner = null).failureOrNull() shouldBe null
            mvcc.grant(id = LeaseId(2L), ttl = 1.seconds, owner = null).failureOrNull() shouldBe null
            mvcc.grant(id = LeaseId(THREE), ttl = 1.seconds, owner = null).failureOrNull() shouldBe
                StoreFailure.TooManyLeases(LEASES)
        }
    }
})
