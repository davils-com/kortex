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

package com.davils.kortex.controlplane.internal.api

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.principal.currentPrincipal
import com.davils.kortex.controlplane.internal.coordination.Coordinator
import com.davils.kortex.controlplane.internal.coordination.Scope
import com.davils.kortex.controlplane.internal.coordination.Tenure
import com.davils.kortex.core.coordination.Claim
import com.davils.kortex.core.coordination.CoordinationFailure
import com.davils.kortex.core.coordination.Fence
import com.davils.kortex.network.api.controlplane.model.ControlPlaneClaimRequest
import com.davils.kortex.network.api.controlplane.model.ControlPlaneError
import com.davils.kortex.network.api.controlplane.model.ControlPlaneErrorCode
import com.davils.kortex.network.api.controlplane.model.ControlPlaneLease
import com.davils.kortex.network.api.controlplane.model.ControlPlaneLeaseRequest
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRecord
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRecordWrite
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneAcquireLeaseResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneClaimResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneDeleteRecordResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneGetRecordResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlanePutRecordResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneReleaseLeaseResponse
import com.davils.kortex.network.api.controlplane.server.ControlPlaneCoordinationService
import kotlin.time.Duration.Companion.seconds

private val coordinationCodes: Map<CoordinationFailure, ControlPlaneErrorCode> = mapOf(
    CoordinationFailure.Fenced to ControlPlaneErrorCode.FENCED,
    CoordinationFailure.Invalid to ControlPlaneErrorCode.INVALID,
    CoordinationFailure.Denied to ControlPlaneErrorCode.DENIED,
    CoordinationFailure.Indeterminate to ControlPlaneErrorCode.INDETERMINATE,
    CoordinationFailure.Unavailable to ControlPlaneErrorCode.UNAVAILABLE,
)

private val conflict: ControlPlaneError = ControlPlaneError(code = ControlPlaneErrorCode.CONFLICT)

private fun errorOf(failure: CoordinationFailure): ControlPlaneError =
    ControlPlaneError(code = coordinationCodes.getValue(failure))

internal class CoordinationApi(private val parts: suspend () -> Parts) : ControlPlaneCoordinationService {
    override suspend fun acquireLease(lease: String, body: ControlPlaneLeaseRequest): ControlPlaneAcquireLeaseResponse {
        val scope = scopeOf(
            lease,
        ) ?: return ControlPlaneAcquireLeaseResponse.Forbidden(errorOf(CoordinationFailure.Denied))
        val ttl = body.ttlSeconds.seconds
        return when (val acquired = coordinator().acquire(scope, body.holder, ttl)) {
            is Outcome.Success -> {
                when (val tenure = acquired.value) {
                    is Tenure.Held -> {
                        ControlPlaneAcquireLeaseResponse.Ok(
                            ControlPlaneLease(
                                name = lease,
                                holder = body.holder,
                                fence = tenure.fence.token,
                                ttlSeconds = body.ttlSeconds,
                            ),
                        )
                    }

                    Tenure.Other -> {
                        ControlPlaneAcquireLeaseResponse.Conflict(conflict)
                    }
                }
            }

            is Outcome.Failure -> {
                acquireRefusal(acquired.failure)
            }
        }
    }

    override suspend fun releaseLease(lease: String, fence: Long): ControlPlaneReleaseLeaseResponse {
        val scope = scopeOf(
            lease,
        ) ?: return ControlPlaneReleaseLeaseResponse.Forbidden(errorOf(CoordinationFailure.Denied))
        return when (val released = coordinator().release(scope, Fence(fence))) {
            is Outcome.Success -> ControlPlaneReleaseLeaseResponse.NoContent
            is Outcome.Failure -> releaseRefusal(released.failure)
        }
    }

    override suspend fun claim(lease: String, key: String, body: ControlPlaneClaimRequest): ControlPlaneClaimResponse {
        val scope = scopeOf(lease) ?: return ControlPlaneClaimResponse.Forbidden(errorOf(CoordinationFailure.Denied))
        val retention = body.retentionSeconds.seconds
        val claimed = coordinator().claim(scope = scope, fence = Fence(body.fence), key = key, retention = retention)
        return when (claimed) {
            is Outcome.Success -> {
                when (claimed.value) {
                    Claim.CLAIMED -> ControlPlaneClaimResponse.Created
                    Claim.TAKEN -> ControlPlaneClaimResponse.Conflict(conflict)
                }
            }

            is Outcome.Failure -> {
                claimRefusal(claimed.failure)
            }
        }
    }

    override suspend fun getRecord(lease: String, key: String): ControlPlaneGetRecordResponse {
        val scope = scopeOf(
            lease,
        ) ?: return ControlPlaneGetRecordResponse.Forbidden(errorOf(CoordinationFailure.Denied))
        return when (val loaded = coordinator().load(scope, key)) {
            is Outcome.Success -> {
                loaded.value?.let { value ->
                    ControlPlaneGetRecordResponse.Ok(
                        ControlPlaneRecord(value),
                    )
                }
                    ?: ControlPlaneGetRecordResponse.NotFound(ControlPlaneError(code = ControlPlaneErrorCode.MISSING))
            }

            is Outcome.Failure -> {
                getRefusal(loaded.failure)
            }
        }
    }

    override suspend fun putRecord(
        lease: String,
        key: String,
        body: ControlPlaneRecordWrite,
    ): ControlPlanePutRecordResponse {
        val scope = scopeOf(
            lease,
        ) ?: return ControlPlanePutRecordResponse.Forbidden(errorOf(CoordinationFailure.Denied))
        val saved = coordinator().save(scope = scope, fence = Fence(body.fence), key = key, value = body.value)
        return when (saved) {
            is Outcome.Success -> ControlPlanePutRecordResponse.NoContent
            is Outcome.Failure -> putRefusal(saved.failure)
        }
    }

    override suspend fun deleteRecord(lease: String, key: String, fence: Long): ControlPlaneDeleteRecordResponse {
        val scope = scopeOf(
            lease,
        ) ?: return ControlPlaneDeleteRecordResponse.Forbidden(errorOf(CoordinationFailure.Denied))
        return when (val removed = coordinator().remove(scope, Fence(fence), key)) {
            is Outcome.Success -> ControlPlaneDeleteRecordResponse.NoContent
            is Outcome.Failure -> deleteRefusal(removed.failure)
        }
    }

    private suspend fun coordinator(): Coordinator = parts().coordinator

    private suspend fun scopeOf(lease: String): Scope? {
        val caller = parts().authorizer.callerOf(currentPrincipal()?.id)
        val service = caller?.service ?: return null
        return Scope(service = service, lease = lease)
    }

    private fun <R> refusalOf(
        failure: CoordinationFailure,
        known: Map<CoordinationFailure, (ControlPlaneError) -> R>,
        otherwise: (ControlPlaneError) -> R,
    ): R {
        val make = known[failure] ?: otherwise
        return make(errorOf(failure))
    }

    private fun acquireRefusal(failure: CoordinationFailure): ControlPlaneAcquireLeaseResponse = refusalOf(
        failure = failure,
        known = mapOf(
            CoordinationFailure.Invalid to ControlPlaneAcquireLeaseResponse::BadRequest,
            CoordinationFailure.Denied to ControlPlaneAcquireLeaseResponse::Forbidden,
        ),
        otherwise = ControlPlaneAcquireLeaseResponse::ServiceUnavailable,
    )

    private fun releaseRefusal(failure: CoordinationFailure): ControlPlaneReleaseLeaseResponse = refusalOf(
        failure = failure,
        known = mapOf(
            CoordinationFailure.Fenced to ControlPlaneReleaseLeaseResponse::PreconditionFailed,
            CoordinationFailure.Invalid to ControlPlaneReleaseLeaseResponse::Forbidden,
            CoordinationFailure.Denied to ControlPlaneReleaseLeaseResponse::Forbidden,
        ),
        otherwise = ControlPlaneReleaseLeaseResponse::ServiceUnavailable,
    )

    private fun claimRefusal(failure: CoordinationFailure): ControlPlaneClaimResponse = refusalOf(
        failure = failure,
        known = mapOf(
            CoordinationFailure.Fenced to ControlPlaneClaimResponse::PreconditionFailed,
            CoordinationFailure.Invalid to ControlPlaneClaimResponse::BadRequest,
            CoordinationFailure.Denied to ControlPlaneClaimResponse::Forbidden,
        ),
        otherwise = ControlPlaneClaimResponse::ServiceUnavailable,
    )

    private fun getRefusal(failure: CoordinationFailure): ControlPlaneGetRecordResponse = refusalOf(
        failure = failure,
        known = mapOf(
            CoordinationFailure.Invalid to ControlPlaneGetRecordResponse::Forbidden,
            CoordinationFailure.Denied to ControlPlaneGetRecordResponse::Forbidden,
        ),
        otherwise = ControlPlaneGetRecordResponse::ServiceUnavailable,
    )

    private fun putRefusal(failure: CoordinationFailure): ControlPlanePutRecordResponse = refusalOf(
        failure = failure,
        known = mapOf(
            CoordinationFailure.Fenced to ControlPlanePutRecordResponse::PreconditionFailed,
            CoordinationFailure.Invalid to ControlPlanePutRecordResponse::BadRequest,
            CoordinationFailure.Denied to ControlPlanePutRecordResponse::Forbidden,
        ),
        otherwise = ControlPlanePutRecordResponse::ServiceUnavailable,
    )

    private fun deleteRefusal(failure: CoordinationFailure): ControlPlaneDeleteRecordResponse = refusalOf(
        failure = failure,
        known = mapOf(
            CoordinationFailure.Fenced to ControlPlaneDeleteRecordResponse::PreconditionFailed,
            CoordinationFailure.Invalid to ControlPlaneDeleteRecordResponse::Forbidden,
            CoordinationFailure.Denied to ControlPlaneDeleteRecordResponse::Forbidden,
        ),
        otherwise = ControlPlaneDeleteRecordResponse::ServiceUnavailable,
    )
}
