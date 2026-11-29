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
import com.davils.kortex.store.LeaseId
import com.davils.kortex.store.Limits
import com.davils.kortex.store.Operation
import com.davils.kortex.store.Revision
import com.davils.kortex.store.Txn
import com.davils.kortex.store.api.model.StoreCompare
import com.davils.kortex.store.api.model.StoreCompareTarget
import com.davils.kortex.store.api.model.StoreComparison
import com.davils.kortex.store.api.model.StoreDeleteRequest
import com.davils.kortex.store.api.model.StoreKeyRange
import com.davils.kortex.store.api.model.StoreOperation
import com.davils.kortex.store.api.model.StorePutRequest
import com.davils.kortex.store.api.model.StoreRangeKind
import com.davils.kortex.store.api.model.StoreRangeRequest
import com.davils.kortex.store.api.model.StoreTxnRequest

private val ranges: Map<StoreRangeKind, (Key?, Key?) -> KeyRange?> = mapOf(
    StoreRangeKind.SINGLE to { key, end -> key?.takeIf { end == null }?.let(KeyRange::Single) },
    StoreRangeKind.PREFIX to { key, end -> key?.takeIf { end == null }?.let(KeyRange::Prefix) },
    StoreRangeKind.FROM to { key, end -> key?.takeIf { end == null }?.let(KeyRange::From) },
    StoreRangeKind.BETWEEN to { key, end -> betweenOf(key, end) },
    StoreRangeKind.ALL to { key, end -> KeyRange.All.takeIf { key == null && end == null } },
)

private val comparisons: Map<StoreComparison, Comparison> = mapOf(
    StoreComparison.EQUAL to Comparison.Equal,
    StoreComparison.NOT_EQUAL to Comparison.NotEqual,
    StoreComparison.GREATER to Comparison.Greater,
    StoreComparison.LESS to Comparison.Less,
)

private val compares: Map<StoreCompareTarget, (Key, Comparison, StoreCompare) -> Compare?> = mapOf(
    StoreCompareTarget.VALUE to { key, comparison, wire ->
        wire.value?.let(::valueOf)?.let { value -> Compare.Value(key = key, comparison = comparison, value = value) }
    },
    StoreCompareTarget.VERSION to { key, comparison, wire ->
        wire.number?.let { version -> Compare.Version(key = key, comparison = comparison, version = version) }
    },
    StoreCompareTarget.CREATE_REVISION to { key, comparison, wire ->
        wire.number?.let { number ->
            Compare.CreateRevision(
                key = key,
                comparison = comparison,
                revision = Revision(number),
            )
        }
    },
    StoreCompareTarget.MOD_REVISION to { key, comparison, wire ->
        wire.number?.let { number ->
            Compare.ModRevision(
                key = key,
                comparison = comparison,
                revision = Revision(number),
            )
        }
    },
    StoreCompareTarget.LEASE to { key, comparison, wire ->
        wire.number?.let { number -> Compare.Lease(key = key, comparison = comparison, lease = leaseOrNone(number)) }
    },
)

internal fun rangeOf(wire: StoreKeyRange): KeyRange? = rangeOf(kind = wire.kind, key = wire.key, end = wire.end)

internal fun rangeOf(kind: StoreRangeKind, key: String?, end: String?): KeyRange? {
    val start = key?.let(::keyOf)
    val stop = end?.let(::keyOf)
    val isDecoded = (key == null || start != null) && (end == null || stop != null)
    return ranges[kind]?.takeIf { isDecoded }?.invoke(start, stop)
}

internal fun rangeOf(wire: StoreRangeRequest): Operation.Range? {
    val range = rangeOf(wire.range) ?: return null
    return Operation.Range(
        range = range,
        limit = wire.limit ?: Limits.DEFAULT_RANGE_LIMIT,
        revision = wire.revision?.let(::Revision),
        isKeysOnly = wire.keysOnly == true,
        isCountOnly = wire.countOnly == true,
    )
}

internal fun putOf(wire: StorePutRequest): Operation.Put? {
    val key = keyOf(wire.key)
    val value = valueOf(wire.value)
    if (key == null || value == null) return null
    return Operation.Put(
        key = key,
        value = value,
        lease = wire.lease?.let(::LeaseId),
        isPreviousReturned = wire.previous == true,
    )
}

internal fun deleteOf(wire: StoreDeleteRequest): Operation.Delete? {
    val range = rangeOf(wire.range) ?: return null
    return Operation.Delete(range = range, isPreviousReturned = wire.previous == true)
}

internal fun txnOf(wire: StoreTxnRequest): Txn? {
    val given = wire.failure.orEmpty()
    val conditions = wire.compares.mapNotNull(::compareOf)
    val success = wire.success.mapNotNull(::operationOf)
    val failure = given.mapNotNull(::operationOf)
    val isComplete = conditions.size == wire.compares.size && success.size == wire.success.size
    if (!isComplete || failure.size != given.size) return null
    return Txn(compares = conditions, success = success, failure = failure)
}

private fun compareOf(wire: StoreCompare): Compare? {
    val key = keyOf(wire.key)
    val comparison = comparisons[wire.comparison]
    if (key == null || comparison == null) return null
    return compares[wire.target]?.invoke(key, comparison, wire)
}

private fun operationOf(wire: StoreOperation): Operation? {
    val given = listOfNotNull(wire.range, wire.put, wire.delete)
    if (given.size != 1) return null
    return wire.range?.let(::rangeOf) ?: wire.put?.let(::putOf) ?: wire.delete?.let(::deleteOf)
}

private fun betweenOf(key: Key?, end: Key?): KeyRange? {
    if (key == null || end == null || key >= end) return null
    return KeyRange.Between(start = key, end = end)
}

private fun leaseOrNone(number: Long): LeaseId? = number.takeIf { value -> value > 0L }?.let(::LeaseId)
