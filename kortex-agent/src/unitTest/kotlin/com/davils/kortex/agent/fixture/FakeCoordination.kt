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

package com.davils.kortex.agent.fixture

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
import java.util.concurrent.atomic.AtomicInteger

internal class FakeCoordination : ControlPlaneCoordinationService {
    @Volatile
    var code: ControlPlaneErrorCode? = null

    @Volatile
    var released: Long? = null

    @Volatile
    var isFailing: Boolean = false

    val acquired: AtomicInteger = AtomicInteger()

    override suspend fun acquireLease(lease: String, body: ControlPlaneLeaseRequest): ControlPlaneAcquireLeaseResponse {
        acquired.incrementAndGet()
        val error = errorOrNull() ?: return ControlPlaneAcquireLeaseResponse.Ok(
            ControlPlaneLease(name = lease, holder = body.holder, fence = FENCE, ttlSeconds = body.ttlSeconds),
        )
        val made = mapOf<ControlPlaneErrorCode, (ControlPlaneError) -> ControlPlaneAcquireLeaseResponse>(
            ControlPlaneErrorCode.CONFLICT to { found -> ControlPlaneAcquireLeaseResponse.Conflict(found) },
            ControlPlaneErrorCode.INVALID to { found -> ControlPlaneAcquireLeaseResponse.BadRequest(found) },
            ControlPlaneErrorCode.DENIED to { found -> ControlPlaneAcquireLeaseResponse.Forbidden(found) },
        )
        return made[error.code]?.invoke(error) ?: ControlPlaneAcquireLeaseResponse.ServiceUnavailable(error)
    }

    override suspend fun releaseLease(lease: String, fence: Long): ControlPlaneReleaseLeaseResponse {
        released = fence
        return ControlPlaneReleaseLeaseResponse.NoContent
    }

    override suspend fun claim(lease: String, key: String, body: ControlPlaneClaimRequest): ControlPlaneClaimResponse {
        val error = errorOrNull() ?: return ControlPlaneClaimResponse.Created
        val made = mapOf<ControlPlaneErrorCode, (ControlPlaneError) -> ControlPlaneClaimResponse>(
            ControlPlaneErrorCode.CONFLICT to { found -> ControlPlaneClaimResponse.Conflict(found) },
            ControlPlaneErrorCode.FENCED to { found -> ControlPlaneClaimResponse.PreconditionFailed(found) },
            ControlPlaneErrorCode.INVALID to { found -> ControlPlaneClaimResponse.BadRequest(found) },
            ControlPlaneErrorCode.DENIED to { found -> ControlPlaneClaimResponse.Forbidden(found) },
        )
        return made[error.code]?.invoke(error) ?: ControlPlaneClaimResponse.ServiceUnavailable(error)
    }

    override suspend fun getRecord(lease: String, key: String): ControlPlaneGetRecordResponse {
        val error = errorOrNull() ?: return ControlPlaneGetRecordResponse.Ok(ControlPlaneRecord(value = key))
        val made = mapOf<ControlPlaneErrorCode, (ControlPlaneError) -> ControlPlaneGetRecordResponse>(
            ControlPlaneErrorCode.MISSING to { found -> ControlPlaneGetRecordResponse.NotFound(found) },
            ControlPlaneErrorCode.DENIED to { found -> ControlPlaneGetRecordResponse.Forbidden(found) },
        )
        return made[error.code]?.invoke(error) ?: ControlPlaneGetRecordResponse.ServiceUnavailable(error)
    }

    override suspend fun putRecord(
        lease: String,
        key: String,
        body: ControlPlaneRecordWrite,
    ): ControlPlanePutRecordResponse {
        val error = errorOrNull() ?: return ControlPlanePutRecordResponse.NoContent
        val made = mapOf<ControlPlaneErrorCode, (ControlPlaneError) -> ControlPlanePutRecordResponse>(
            ControlPlaneErrorCode.FENCED to { found -> ControlPlanePutRecordResponse.PreconditionFailed(found) },
            ControlPlaneErrorCode.INVALID to { found -> ControlPlanePutRecordResponse.BadRequest(found) },
            ControlPlaneErrorCode.DENIED to { found -> ControlPlanePutRecordResponse.Forbidden(found) },
        )
        return made[error.code]?.invoke(error) ?: ControlPlanePutRecordResponse.ServiceUnavailable(error)
    }

    override suspend fun deleteRecord(lease: String, key: String, fence: Long): ControlPlaneDeleteRecordResponse {
        val error = errorOrNull() ?: return ControlPlaneDeleteRecordResponse.NoContent
        val made = mapOf<ControlPlaneErrorCode, (ControlPlaneError) -> ControlPlaneDeleteRecordResponse>(
            ControlPlaneErrorCode.FENCED to { found -> ControlPlaneDeleteRecordResponse.PreconditionFailed(found) },
            ControlPlaneErrorCode.DENIED to { found -> ControlPlaneDeleteRecordResponse.Forbidden(found) },
        )
        return made[error.code]?.invoke(error) ?: ControlPlaneDeleteRecordResponse.ServiceUnavailable(error)
    }

    private fun errorOrNull(): ControlPlaneError? {
        check(!isFailing) { "The fake control plane fails" }
        return code?.let(::ControlPlaneError)
    }

    companion object {
        const val FENCE: Long = 42L
    }
}
