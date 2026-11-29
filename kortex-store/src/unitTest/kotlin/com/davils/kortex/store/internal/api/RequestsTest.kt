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

package com.davils.kortex.store.internal.api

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
import com.davils.kortex.store.TxnResult
import com.davils.kortex.store.WatchEvent
import com.davils.kortex.store.api.model.StoreCompare
import com.davils.kortex.store.api.model.StoreCompareTarget
import com.davils.kortex.store.api.model.StoreComparison
import com.davils.kortex.store.api.model.StoreDeleteRequest
import com.davils.kortex.store.api.model.StoreErrorCode
import com.davils.kortex.store.api.model.StoreOperation
import com.davils.kortex.store.api.model.StorePutRequest
import com.davils.kortex.store.api.model.StoreRangeKind
import com.davils.kortex.store.api.model.StoreRangeRequest
import com.davils.kortex.store.api.model.StoreTxnRequest
import com.davils.kortex.store.api.model.StoreWatchEventType
import com.davils.kortex.store.internal.api.fixture.encoded
import com.davils.kortex.store.internal.api.fixture.failures
import com.davils.kortex.store.internal.api.fixture.wireRangeOf
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.encodeToByteString

private const val BROKEN: String = "%"
private const val UNKNOWN: String = "unknown"

private val key: String = encoded("a")

private val stored: KeyValue = KeyValue(
    key = Key.of("a"),
    value = "1".encodeToByteString(),
    createRevision = Revision.FIRST,
    modRevision = Revision.FIRST,
    version = 1L,
    lease = LeaseId(1L),
)

private fun compareOf(target: StoreCompareTarget, value: String? = null, number: Long? = null): StoreCompare =
    StoreCompare(key = key, target = target, comparison = StoreComparison.EQUAL, value = value, number = number)

private fun txnWith(compare: StoreCompare): Compare? {
    val txn = txnOf(StoreTxnRequest(compares = listOf(compare), success = emptyList())) ?: return null
    return txn.compares.single()
}

class RequestsTest : FunSpec({
    context("the bytes of a request") {
        test("are base64 within the limits of keys and values") {
            keyOf(key) shouldBe Key.of("a")
            keyOf("") shouldBe null
            keyOf(BROKEN) shouldBe null
            valueOf("") shouldBe ByteString()
            valueOf(encoded("x".repeat(Limits.MAX_VALUE_BYTES + 1))) shouldBe null
            textOf("a".encodeToByteString()) shouldBe key
        }
    }

    context("a range of a request") {
        test("names a key only where its kind needs one") {
            rangeOf(wireRangeOf(StoreRangeKind.SINGLE, key = "a")) shouldBe KeyRange.Single(Key.of("a"))
            rangeOf(wireRangeOf(StoreRangeKind.PREFIX, key = "a")) shouldBe KeyRange.Prefix(Key.of("a"))
            rangeOf(wireRangeOf(StoreRangeKind.FROM, key = "a")) shouldBe KeyRange.From(Key.of("a"))
            rangeOf(
                wireRangeOf(StoreRangeKind.BETWEEN, key = "a", end = "b"),
            ) shouldBe KeyRange.Between(start = Key.of("a"), end = Key.of("b"))
            rangeOf(wireRangeOf(StoreRangeKind.ALL)) shouldBe KeyRange.All
            rangeOf(wireRangeOf(StoreRangeKind.SINGLE, key = "a", end = "b")) shouldBe null
            rangeOf(wireRangeOf(StoreRangeKind.BETWEEN, key = "b", end = "a")) shouldBe null
            rangeOf(wireRangeOf(StoreRangeKind.BETWEEN, key = "a")) shouldBe null
            rangeOf(wireRangeOf(StoreRangeKind.BETWEEN, end = "a")) shouldBe null
            rangeOf(wireRangeOf(StoreRangeKind.ALL, end = "a")) shouldBe null
            rangeOf(kind = StoreRangeKind.SINGLE, key = BROKEN, end = null) shouldBe null
            rangeOf(kind = StoreRangeKind.SINGLE, key = key, end = BROKEN) shouldBe null
            rangeOf(kind = StoreRangeKind(UNKNOWN), key = key, end = null) shouldBe null
        }
    }

    context("an operation of a request") {
        test("becomes the operation of the store or nothing") {
            val range = StoreRangeRequest(
                range = wireRangeOf(StoreRangeKind.ALL),
                limit = 1,
                revision = 1L,
                keysOnly = true,
                countOnly = true,
            )
            rangeOf(range) shouldBe Operation.Range(
                range = KeyRange.All,
                limit = 1,
                revision = Revision.FIRST,
                isKeysOnly = true,
                isCountOnly = true,
            )
            rangeOf(StoreRangeRequest(range = wireRangeOf(StoreRangeKind.SINGLE))) shouldBe null
            val put = putOf(StorePutRequest(key = key, value = key, lease = 1L, previous = true))
            put shouldBe Operation.Put(
                key = Key.of("a"),
                value = "a".encodeToByteString(),
                lease = LeaseId(1L),
                isPreviousReturned = true,
            )
            putOf(StorePutRequest(key = BROKEN, value = key)) shouldBe null
            putOf(StorePutRequest(key = key, value = BROKEN)) shouldBe null
            deleteOf(StoreDeleteRequest(range = wireRangeOf(StoreRangeKind.ALL), previous = true)) shouldBe
                Operation.Delete(KeyRange.All, isPreviousReturned = true)
            deleteOf(StoreDeleteRequest(range = wireRangeOf(StoreRangeKind.SINGLE))) shouldBe null
        }

        test("of a transaction names exactly one operation each") {
            val put = StorePutRequest(key = key, value = key)
            val delete = StoreDeleteRequest(range = wireRangeOf(StoreRangeKind.ALL))
            val range = StoreRangeRequest(range = wireRangeOf(StoreRangeKind.ALL))
            val operations = listOf(
                StoreOperation(put = put),
                StoreOperation(delete = delete),
                StoreOperation(range = range),
            )
            val txn = checkNotNull(
                txnOf(StoreTxnRequest(compares = emptyList(), success = operations, failure = operations)),
            )
            txn.success.size shouldBe operations.size
            txnOf(
                StoreTxnRequest(compares = emptyList(), success = listOf(StoreOperation(put = put, delete = delete))),
            ) shouldBe null
            txnOf(
                StoreTxnRequest(compares = emptyList(), success = emptyList(), failure = listOf(StoreOperation())),
            ) shouldBe null
            txnOf(
                StoreTxnRequest(
                    compares = emptyList(),
                    success = listOf(StoreOperation(range = StoreRangeRequest(wireRangeOf(StoreRangeKind.SINGLE)))),
                ),
            ) shouldBe null
        }

        test("of a transaction compares what its target names") {
            txnWith(compareOf(StoreCompareTarget.VALUE, value = key)).shouldBeInstanceOf<Compare.Value>()
            txnWith(compareOf(StoreCompareTarget.VERSION, number = 1L)).shouldBeInstanceOf<Compare.Version>()
            txnWith(
                compareOf(StoreCompareTarget.CREATE_REVISION, number = 1L),
            ).shouldBeInstanceOf<Compare.CreateRevision>()
            txnWith(compareOf(StoreCompareTarget.MOD_REVISION, number = 1L)).shouldBeInstanceOf<Compare.ModRevision>()
            txnWith(
                compareOf(StoreCompareTarget.LEASE, number = 1L),
            ) shouldBe Compare.Lease(Key.of("a"), Comparison.Equal, LeaseId(1L))
            txnWith(
                compareOf(StoreCompareTarget.LEASE, number = 0L),
            ) shouldBe Compare.Lease(Key.of("a"), Comparison.Equal, null)
            txnWith(compareOf(StoreCompareTarget.VALUE)) shouldBe null
            txnWith(compareOf(StoreCompareTarget.VERSION)) shouldBe null
            txnWith(compareOf(StoreCompareTarget.CREATE_REVISION)) shouldBe null
            txnWith(compareOf(StoreCompareTarget.MOD_REVISION)) shouldBe null
            txnWith(compareOf(StoreCompareTarget.LEASE)) shouldBe null
            txnWith(compareOf(StoreCompareTarget(UNKNOWN), number = 1L)) shouldBe null
            txnWith(
                StoreCompare(
                    key = BROKEN,
                    target = StoreCompareTarget.VERSION,
                    comparison = StoreComparison.EQUAL,
                    number = 1L,
                ),
            ) shouldBe null
            txnWith(
                StoreCompare(
                    key = key,
                    target = StoreCompareTarget.VERSION,
                    comparison = StoreComparison(UNKNOWN),
                    number = 1L,
                ),
            ) shouldBe null
            listOf(StoreComparison.NOT_EQUAL, StoreComparison.GREATER, StoreComparison.LESS).map { comparison ->
                txnWith(
                    StoreCompare(key = key, target = StoreCompareTarget.VERSION, comparison = comparison, number = 1L),
                )?.comparison
            } shouldBe listOf(Comparison.NotEqual, Comparison.Greater, Comparison.Less)
        }
    }

    context("an answer") {
        test("writes what the store holds in base64") {
            val wire = keyValueOf(stored)
            wire.lease shouldBe 1L
            wire.value shouldBe encoded("1")
            val results = TxnResult(
                revision = Revision.FIRST,
                isSucceeded = true,
                results = listOf(
                    OperationResult.Range(
                        revision = Revision.FIRST,
                        values = listOf(stored),
                        count = 1L,
                        isMore = false,
                    ),
                    OperationResult.Put(Revision.FIRST, stored),
                    OperationResult.Delete(Revision.FIRST, 1L, listOf(stored)),
                ),
            )
            val txn = txnResultOf(results)
            txn.results.map { result ->
                listOfNotNull(
                    result.range,
                    result.put,
                    result.delete,
                ).size
            } shouldBe listOf(1, 1, 1)
            putResultOf(OperationResult.Put(Revision.FIRST, null)).previous shouldBe null
        }

        test("writes every event and every failure") {
            eventOf(WatchEvent.Put(stored, stored)).type shouldBe StoreWatchEventType.PUT
            val deleted = eventOf(WatchEvent.Delete(Key.of("a"), Revision.FIRST, null))
            deleted.type shouldBe StoreWatchEventType.DELETE
            deleted.previous shouldBe null
            eventOf(WatchEvent.Cancelled(StoreFailure.Closed)).error?.code shouldBe StoreErrorCode.CLOSED
            failures.map { failure -> errorOf(failure).code.isKnown }.all { isKnown -> isKnown } shouldBe true
            errorOf(StoreFailure.Compacted(Revision.FIRST)).revision shouldBe 1L
        }
    }
})
