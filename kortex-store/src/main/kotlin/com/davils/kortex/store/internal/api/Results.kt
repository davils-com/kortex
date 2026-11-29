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

import com.davils.kortex.store.KeyValue
import com.davils.kortex.store.Lease
import com.davils.kortex.store.OperationResult
import com.davils.kortex.store.StoreFailure
import com.davils.kortex.store.StoreStatus
import com.davils.kortex.store.TxnResult
import com.davils.kortex.store.WatchEvent
import com.davils.kortex.store.api.model.StoreDeleteResult
import com.davils.kortex.store.api.model.StoreError
import com.davils.kortex.store.api.model.StoreErrorCode
import com.davils.kortex.store.api.model.StoreKeyValue
import com.davils.kortex.store.api.model.StoreLease
import com.davils.kortex.store.api.model.StoreOperationResult
import com.davils.kortex.store.api.model.StorePutResult
import com.davils.kortex.store.api.model.StoreRangeResult
import com.davils.kortex.store.api.model.StoreTxnResult
import com.davils.kortex.store.api.model.StoreWatchEvent
import com.davils.kortex.store.api.model.StoreWatchEventType
import com.davils.kortex.store.api.model.StoreStatus as WireStatus

internal val invalidRequest: StoreError = StoreError(code = StoreErrorCode.INVALID_REQUEST)

internal fun keyValueOf(value: KeyValue): StoreKeyValue = StoreKeyValue(
    key = textOf(value.key.bytes),
    value = textOf(value.value),
    createRevision = value.createRevision.value,
    modRevision = value.modRevision.value,
    version = value.version,
    lease = value.lease?.value,
)

internal fun rangeResultOf(result: OperationResult.Range): StoreRangeResult = StoreRangeResult(
    revision = result.revision.value,
    values = result.values.map(::keyValueOf),
    count = result.count,
    more = result.isMore,
)

internal fun putResultOf(result: OperationResult.Put): StorePutResult =
    StorePutResult(revision = result.revision.value, previous = result.previous?.let(::keyValueOf))

internal fun deleteResultOf(result: OperationResult.Delete): StoreDeleteResult = StoreDeleteResult(
    revision = result.revision.value,
    deleted = result.deleted,
    previous = result.previous.map(::keyValueOf),
)

internal fun txnResultOf(result: TxnResult): StoreTxnResult = StoreTxnResult(
    revision = result.revision.value,
    succeeded = result.isSucceeded,
    results = result.results.map(::operationResultOf),
)

internal fun leaseOf(lease: Lease): StoreLease = StoreLease(
    id = lease.id.value,
    ttlSeconds = lease.ttl.inWholeSeconds.toInt(),
    remainingMillis = lease.remaining.inWholeMilliseconds,
    keys = lease.keys,
)

internal fun statusOf(status: StoreStatus): WireStatus = WireStatus(
    revision = status.revision.value,
    compacted = status.compacted.value,
    usedBytes = status.usedBytes,
    quotaBytes = status.quotaBytes,
    keys = status.keys,
    leases = status.leases,
    watchers = status.watchers,
)

internal fun eventOf(event: WatchEvent): StoreWatchEvent = when (event) {
    is WatchEvent.Put -> StoreWatchEvent(
        type = StoreWatchEventType.PUT,
        value = keyValueOf(event.value),
        key = textOf(event.value.key.bytes),
        revision = event.value.modRevision.value,
        previous = event.previous?.let(::keyValueOf),
    )

    is WatchEvent.Delete -> StoreWatchEvent(
        type = StoreWatchEventType.DELETE,
        key = textOf(event.key.bytes),
        revision = event.revision.value,
        previous = event.previous?.let(::keyValueOf),
    )

    is WatchEvent.Cancelled -> StoreWatchEvent(type = StoreWatchEventType.CANCELLED, error = errorOf(event.failure))
}

internal fun errorOf(failure: StoreFailure): StoreError = when (failure) {
    is StoreFailure.Compacted -> StoreError(code = StoreErrorCode.COMPACTED, revision = failure.compacted.value)

    is StoreFailure.FutureRevision -> StoreError(
        code = StoreErrorCode.FUTURE_REVISION,
        revision = failure.current.value,
    )

    StoreFailure.DuplicateKey -> StoreError(code = StoreErrorCode.DUPLICATE_KEY)

    is StoreFailure.LeaseNotFound -> StoreError(code = StoreErrorCode.LEASE_NOT_FOUND)

    StoreFailure.InvalidTtl -> StoreError(code = StoreErrorCode.INVALID_TTL)

    is StoreFailure.TooManyLeases -> StoreError(code = StoreErrorCode.TOO_MANY_LEASES)

    is StoreFailure.QuotaExceeded -> StoreError(code = StoreErrorCode.QUOTA_EXCEEDED)

    StoreFailure.PermissionDenied -> StoreError(code = StoreErrorCode.PERMISSION_DENIED)

    StoreFailure.WatchOverflowed -> StoreError(code = StoreErrorCode.WATCH_OVERFLOWED)

    is StoreFailure.TooManyWatchers -> StoreError(code = StoreErrorCode.TOO_MANY_WATCHERS)

    StoreFailure.Closed -> StoreError(code = StoreErrorCode.CLOSED)

    StoreFailure.Unavailable -> StoreError(code = StoreErrorCode.UNAVAILABLE)

    StoreFailure.Indeterminate -> StoreError(code = StoreErrorCode.INDETERMINATE)

    is StoreFailure.TooLarge -> StoreError(code = StoreErrorCode.TOO_LARGE)
}

private fun operationResultOf(result: OperationResult): StoreOperationResult = when (result) {
    is OperationResult.Range -> StoreOperationResult(range = rangeResultOf(result))
    is OperationResult.Put -> StoreOperationResult(put = putResultOf(result))
    is OperationResult.Delete -> StoreOperationResult(delete = deleteResultOf(result))
}
