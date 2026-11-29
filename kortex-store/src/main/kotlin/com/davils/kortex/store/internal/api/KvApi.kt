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

import com.davils.kore.core.outcome.map
import com.davils.kortex.store.Revision
import com.davils.kortex.store.StoreFailure
import com.davils.kortex.store.api.model.StoreCompactRequest
import com.davils.kortex.store.api.model.StoreCompactResult
import com.davils.kortex.store.api.model.StoreDeleteRequest
import com.davils.kortex.store.api.model.StoreError
import com.davils.kortex.store.api.model.StorePutRequest
import com.davils.kortex.store.api.model.StoreRangeRequest
import com.davils.kortex.store.api.model.StoreTxnRequest
import com.davils.kortex.store.api.operation.StoreCompactResponse
import com.davils.kortex.store.api.operation.StoreDeleteResponse
import com.davils.kortex.store.api.operation.StorePutResponse
import com.davils.kortex.store.api.operation.StoreRangeResponse
import com.davils.kortex.store.api.operation.StoreTxnResponse
import com.davils.kortex.store.api.server.StoreKvService

internal class KvApi(private val callers: Callers) : StoreKvService {
    override suspend fun range(body: StoreRangeRequest): StoreRangeResponse {
        val operation = rangeOf(body) ?: return StoreRangeResponse.BadRequest(invalidRequest)
        return callers.answered(::rangeRefusal) { client ->
            client.range(operation).map { result -> StoreRangeResponse.Ok(rangeResultOf(result)) }
        }
    }

    override suspend fun put(body: StorePutRequest): StorePutResponse {
        val operation = putOf(body) ?: return StorePutResponse.BadRequest(invalidRequest)
        return callers.answered(::putRefusal) { client ->
            client.put(operation).map { result -> StorePutResponse.Ok(putResultOf(result)) }
        }
    }

    override suspend fun delete(body: StoreDeleteRequest): StoreDeleteResponse {
        val operation = deleteOf(body) ?: return StoreDeleteResponse.BadRequest(invalidRequest)
        return callers.answered(::deleteRefusal) { client ->
            client.delete(operation).map { result -> StoreDeleteResponse.Ok(deleteResultOf(result)) }
        }
    }

    override suspend fun txn(body: StoreTxnRequest): StoreTxnResponse {
        val txn = txnOf(body) ?: return StoreTxnResponse.BadRequest(invalidRequest)
        return callers.answered(::txnRefusal) { client ->
            client.txn(txn).map { result -> StoreTxnResponse.Ok(txnResultOf(result)) }
        }
    }

    override suspend fun compact(body: StoreCompactRequest): StoreCompactResponse = callers.answered(
        ::compactRefusal,
    ) { client ->
        val compacted = client.compact(Revision(body.revision))
        compacted.map { revision -> StoreCompactResponse.Ok(StoreCompactResult(revision.value)) }
    }

    private fun rangeRefusal(failure: StoreFailure): StoreRangeResponse {
        val error = errorOf(failure)
        return when (refusalOf(failure)) {
            Refusal.Invalid -> StoreRangeResponse.BadRequest(error)
            Refusal.Denied -> StoreRangeResponse.Forbidden(error)
            Refusal.Conflict -> StoreRangeResponse.Conflict(error)
            Refusal.Missing, Refusal.Unavailable, Refusal.Full -> StoreRangeResponse.ServiceUnavailable(error)
        }
    }

    private fun putRefusal(failure: StoreFailure): StorePutResponse {
        val error = errorOf(failure)
        return when (refusalOf(failure)) {
            Refusal.Invalid -> StorePutResponse.BadRequest(error)
            Refusal.Denied -> StorePutResponse.Forbidden(error)
            Refusal.Missing -> StorePutResponse.NotFound(error)
            Refusal.Full -> StorePutResponse.Status507(error)
            Refusal.Conflict, Refusal.Unavailable -> StorePutResponse.ServiceUnavailable(error)
        }
    }

    private fun deleteRefusal(failure: StoreFailure): StoreDeleteResponse {
        val error = errorOf(failure)
        return when (refusalOf(failure)) {
            Refusal.Invalid -> {
                StoreDeleteResponse.BadRequest(error)
            }

            Refusal.Denied -> {
                StoreDeleteResponse.Forbidden(error)
            }

            Refusal.Missing, Refusal.Conflict, Refusal.Unavailable, Refusal.Full -> {
                StoreDeleteResponse.ServiceUnavailable(error)
            }
        }
    }

    private fun txnRefusal(failure: StoreFailure): StoreTxnResponse {
        val error = errorOf(failure)
        return when (refusalOf(failure)) {
            Refusal.Invalid -> StoreTxnResponse.BadRequest(error)
            Refusal.Denied -> StoreTxnResponse.Forbidden(error)
            Refusal.Missing -> StoreTxnResponse.NotFound(error)
            Refusal.Conflict -> StoreTxnResponse.Conflict(error)
            Refusal.Full -> StoreTxnResponse.Status507(error)
            Refusal.Unavailable -> StoreTxnResponse.ServiceUnavailable(error)
        }
    }

    private fun compactRefusal(failure: StoreFailure): StoreCompactResponse {
        val error: StoreError = errorOf(failure)
        return when (refusalOf(failure)) {
            Refusal.Denied -> {
                StoreCompactResponse.Forbidden(error)
            }

            Refusal.Conflict -> {
                StoreCompactResponse.Conflict(error)
            }

            Refusal.Invalid, Refusal.Missing, Refusal.Unavailable, Refusal.Full -> {
                StoreCompactResponse.ServiceUnavailable(error)
            }
        }
    }
}
