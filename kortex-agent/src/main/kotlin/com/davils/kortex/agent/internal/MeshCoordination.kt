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

@file:OptIn(DavilsInternal::class)

package com.davils.kortex.agent.internal

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.core.coordination.Acquisition
import com.davils.kortex.core.coordination.Claim
import com.davils.kortex.core.coordination.Coordination
import com.davils.kortex.core.coordination.CoordinationFailure
import com.davils.kortex.core.coordination.Fence
import com.davils.kortex.core.coordination.Leadership
import com.davils.kortex.core.coordination.campaigned
import com.davils.kortex.network.api.controlplane.client.ControlPlaneCoordinationClient
import com.davils.kortex.network.api.controlplane.model.ControlPlaneClaimRequest
import com.davils.kortex.network.api.controlplane.model.ControlPlaneError
import com.davils.kortex.network.api.controlplane.model.ControlPlaneErrorCode
import com.davils.kortex.network.api.controlplane.model.ControlPlaneLeaseRequest
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRecordWrite
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneAcquireLeaseResult
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneClaimResult
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneDeleteRecordResult
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneGetRecordResult
import com.davils.kortex.network.api.controlplane.operation.ControlPlanePutRecordResult
import kotlinx.coroutines.flow.Flow
import kotlin.reflect.KClass
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

private val ttls: ClosedRange<Duration> = 2.seconds..5.minutes

private val claims: Map<KClass<out ControlPlaneClaimResult>, Outcome<Claim, CoordinationFailure>> = mapOf(
    ControlPlaneClaimResult.Created::class to Outcome.Success(Claim.CLAIMED),
    ControlPlaneClaimResult.Conflict::class to Outcome.Success(Claim.TAKEN),
    ControlPlaneClaimResult.PreconditionFailed::class to Outcome.Failure(CoordinationFailure.Fenced),
    ControlPlaneClaimResult.BadRequest::class to Outcome.Failure(CoordinationFailure.Invalid),
    ControlPlaneClaimResult.Forbidden::class to Outcome.Failure(CoordinationFailure.Denied),
)

private val loads: Map<KClass<out ControlPlaneGetRecordResult>, Outcome<String?, CoordinationFailure>> = mapOf(
    ControlPlaneGetRecordResult.NotFound::class to Outcome.Success(null),
    ControlPlaneGetRecordResult.Forbidden::class to Outcome.Failure(CoordinationFailure.Denied),
)

private val saves: Map<KClass<out ControlPlanePutRecordResult>, Outcome<Unit, CoordinationFailure>> = mapOf(
    ControlPlanePutRecordResult.NoContent::class to Outcome.Success(Unit),
    ControlPlanePutRecordResult.PreconditionFailed::class to Outcome.Failure(CoordinationFailure.Fenced),
    ControlPlanePutRecordResult.BadRequest::class to Outcome.Failure(CoordinationFailure.Invalid),
    ControlPlanePutRecordResult.Forbidden::class to Outcome.Failure(CoordinationFailure.Denied),
)

private val removes: Map<KClass<out ControlPlaneDeleteRecordResult>, Outcome<Unit, CoordinationFailure>> = mapOf(
    ControlPlaneDeleteRecordResult.NoContent::class to Outcome.Success(Unit),
    ControlPlaneDeleteRecordResult.PreconditionFailed::class to Outcome.Failure(CoordinationFailure.Fenced),
    ControlPlaneDeleteRecordResult.Forbidden::class to Outcome.Failure(CoordinationFailure.Denied),
)

internal class MeshCoordination(
    private val client: ControlPlaneCoordinationClient,
    private val timeSource: TimeSource.WithComparableMarks,
) : Coordination {
    override fun campaign(lease: String, holder: String, ttl: Duration): Flow<Leadership> {
        require(ttl in ttls) { "The time to live of a lease is between 2 seconds and 5 minutes" }
        val request = ControlPlaneLeaseRequest(holder = holder, ttlSeconds = ttl.inWholeSeconds.toInt())
        return campaigned(
            ttl = ttl,
            timeSource = timeSource,
            acquire = { acquisitionOf(client.acquireLease(lease, request)) },
            release = { fence -> client.releaseLease(lease, fence.token) },
        )
    }

    override suspend fun claim(
        lease: String,
        fence: Fence,
        key: String,
        retention: Duration,
    ): Outcome<Claim, CoordinationFailure> {
        val request = ControlPlaneClaimRequest(fence = fence.token, retentionSeconds = retention.inWholeSeconds.toInt())
        val claimed = client.claim(lease = lease, key = key, body = request)
        val unavailable = (claimed as? ControlPlaneClaimResult.ServiceUnavailable)?.body
        return claims[claimed::class] ?: written(unavailable)
    }

    override suspend fun load(lease: String, key: String): Outcome<String?, CoordinationFailure> {
        val loaded = client.getRecord(lease = lease, key = key)
        val found = (loaded as? ControlPlaneGetRecordResult.Ok)?.let { ok -> Outcome.Success(ok.body.value) }
        return found ?: loads[loaded::class] ?: Outcome.Failure(CoordinationFailure.Unavailable)
    }

    override suspend fun save(
        lease: String,
        fence: Fence,
        key: String,
        value: String,
    ): Outcome<Unit, CoordinationFailure> {
        val request = ControlPlaneRecordWrite(fence = fence.token, value = value)
        val saved = client.putRecord(lease = lease, key = key, body = request)
        val unavailable = (saved as? ControlPlanePutRecordResult.ServiceUnavailable)?.body
        return saves[saved::class] ?: written(unavailable)
    }

    override suspend fun remove(lease: String, fence: Fence, key: String): Outcome<Unit, CoordinationFailure> {
        val removed = client.deleteRecord(lease = lease, key = key, fence = fence.token)
        val unavailable = (removed as? ControlPlaneDeleteRecordResult.ServiceUnavailable)?.body
        return removes[removed::class] ?: written(unavailable)
    }

    override fun toString(): String = "MeshCoordination"

    private fun acquisitionOf(result: ControlPlaneAcquireLeaseResult): Acquisition {
        val held = (result as? ControlPlaneAcquireLeaseResult.Ok)?.let { ok -> Acquisition.Held(Fence(ok.body.fence)) }
        val refused = Acquisition.Refused.takeIf { result is ControlPlaneAcquireLeaseResult.Conflict }
        return held ?: refused ?: Acquisition.Failed
    }

    private fun <T> written(error: ControlPlaneError?): Outcome<T, CoordinationFailure> {
        val isUnavailable = error != null && error.code != ControlPlaneErrorCode.INDETERMINATE
        return Outcome.Failure(
            CoordinationFailure.Unavailable.takeIf { isUnavailable } ?: CoordinationFailure.Indeterminate,
        )
    }
}
