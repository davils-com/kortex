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
import com.davils.kortex.store.LeaseId
import com.davils.kortex.store.StoreFailure
import com.davils.kortex.store.api.model.StoreCompactResult
import com.davils.kortex.store.api.model.StoreLeaseRequest
import com.davils.kortex.store.api.operation.StoreGrantLeaseResponse
import com.davils.kortex.store.api.operation.StoreKeepAliveLeaseResponse
import com.davils.kortex.store.api.operation.StoreLeaseResponse
import com.davils.kortex.store.api.operation.StoreRevokeLeaseResponse
import com.davils.kortex.store.api.server.StoreLeasesService
import kotlin.time.Duration.Companion.seconds

internal class LeasesApi(private val callers: Callers) : StoreLeasesService {
    override suspend fun grantLease(body: StoreLeaseRequest): StoreGrantLeaseResponse = callers.answered(
        ::grantRefusal,
    ) { client ->
        client.grant(body.ttlSeconds.seconds).map { lease -> StoreGrantLeaseResponse.Ok(leaseOf(lease)) }
    }

    override suspend fun keepAliveLease(lease: Long): StoreKeepAliveLeaseResponse = callers.answered(
        ::keepAliveRefusal,
    ) { client ->
        client.keepAlive(LeaseId(lease)).map { kept -> StoreKeepAliveLeaseResponse.Ok(leaseOf(kept)) }
    }

    override suspend fun lease(lease: Long): StoreLeaseResponse = callers.answered(::leaseRefusal) { client ->
        client.lease(LeaseId(lease)).map { found -> StoreLeaseResponse.Ok(leaseOf(found)) }
    }

    override suspend fun revokeLease(lease: Long): StoreRevokeLeaseResponse = callers.answered(
        ::revokeRefusal,
    ) { client ->
        val revoked = client.revoke(LeaseId(lease))
        revoked.map { revision -> StoreRevokeLeaseResponse.Ok(StoreCompactResult(revision.value)) }
    }

    private fun grantRefusal(failure: StoreFailure): StoreGrantLeaseResponse {
        val error = errorOf(failure)
        return when (refusalOf(failure)) {
            Refusal.Invalid -> {
                StoreGrantLeaseResponse.BadRequest(error)
            }

            Refusal.Denied -> {
                StoreGrantLeaseResponse.Forbidden(error)
            }

            Refusal.Missing, Refusal.Conflict, Refusal.Unavailable, Refusal.Full -> {
                StoreGrantLeaseResponse.ServiceUnavailable(error)
            }
        }
    }

    private fun keepAliveRefusal(failure: StoreFailure): StoreKeepAliveLeaseResponse {
        val error = errorOf(failure)
        return when (refusalOf(failure)) {
            Refusal.Missing, Refusal.Denied -> {
                StoreKeepAliveLeaseResponse.NotFound(error)
            }

            Refusal.Invalid, Refusal.Conflict, Refusal.Unavailable, Refusal.Full -> {
                StoreKeepAliveLeaseResponse.ServiceUnavailable(error)
            }
        }
    }

    private fun leaseRefusal(failure: StoreFailure): StoreLeaseResponse {
        val error = errorOf(failure)
        return when (refusalOf(failure)) {
            Refusal.Missing, Refusal.Denied -> {
                StoreLeaseResponse.NotFound(error)
            }

            Refusal.Invalid, Refusal.Conflict, Refusal.Unavailable, Refusal.Full -> {
                StoreLeaseResponse.ServiceUnavailable(error)
            }
        }
    }

    private fun revokeRefusal(failure: StoreFailure): StoreRevokeLeaseResponse {
        val error = errorOf(failure)
        return when (refusalOf(failure)) {
            Refusal.Missing, Refusal.Denied -> {
                StoreRevokeLeaseResponse.NotFound(error)
            }

            Refusal.Invalid, Refusal.Conflict, Refusal.Unavailable, Refusal.Full -> {
                StoreRevokeLeaseResponse.ServiceUnavailable(error)
            }
        }
    }
}
