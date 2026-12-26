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

import com.davils.kortex.network.api.controlplane.model.ControlPlaneError
import com.davils.kortex.network.api.controlplane.model.ControlPlaneErrorCode
import com.davils.kortex.network.api.controlplane.model.ControlPlaneHeartbeat
import com.davils.kortex.network.api.controlplane.model.ControlPlaneInstance
import com.davils.kortex.network.api.controlplane.model.ControlPlaneLocality
import com.davils.kortex.network.api.controlplane.model.ControlPlaneSignals
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneDeleteInstanceResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneDrainInstanceResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneGetInstanceResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneHeartbeatInstanceResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneListInstancesResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlanePutInstanceResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneWatchInstancesResponse
import com.davils.kortex.network.api.controlplane.server.ControlPlaneInstancesService

private val denied: ControlPlaneError = ControlPlaneError(ControlPlaneErrorCode.DENIED)
private val invalid: ControlPlaneError = ControlPlaneError(ControlPlaneErrorCode.INVALID)
private val missing: ControlPlaneError = ControlPlaneError(ControlPlaneErrorCode.MISSING)
private val conflict: ControlPlaneError = ControlPlaneError(ControlPlaneErrorCode.CONFLICT)

internal class FakeInstances : ControlPlaneInstancesService {
    @Volatile
    var stored: ControlPlaneInstance? = null

    @Volatile
    var puts: Int = 0

    @Volatile
    var heartbeats: Int = 0

    var signals: ControlPlaneSignals? = null

    @Volatile
    var isDraining: Boolean = false

    @Volatile
    var isUnavailable: Boolean = false

    @Volatile
    var isZoneUnknown: Boolean = false

    @Volatile
    var isUndeletable: Boolean = false

    @Volatile
    var deletes: Int = 0

    @Volatile
    var locality: ControlPlaneLocality? = null

    private var next: Long = 0L

    fun bump(version: Long) {
        val found = checkNotNull(stored)
        stored = found.copy(metadata = found.metadata.copy(resourceVersion = version))
        next = version
    }

    override suspend fun putInstance(name: String, body: ControlPlaneInstance): ControlPlanePutInstanceResponse {
        puts += 1
        val known = stored?.metadata
        val isFitting = known?.resourceVersion == body.metadata.resourceVersion
        val refusal = ControlPlanePutInstanceResponse.Forbidden(denied).takeIf { isUnavailable }
        val invalidity = ControlPlanePutInstanceResponse.BadRequest(invalid).takeIf { isZoneUnknown }
        val conflicting = ControlPlanePutInstanceResponse.Conflict(conflict).takeUnless { isFitting }
        return refusal ?: invalidity ?: conflicting ?: written(body)
    }

    private fun written(body: ControlPlaneInstance): ControlPlanePutInstanceResponse {
        next += 1
        val ordered = body.status.copy(draining = isDraining)
        val written = body.copy(metadata = body.metadata.copy(resourceVersion = next), status = ordered)
        stored = written
        return ControlPlanePutInstanceResponse.Ok(written)
    }

    override suspend fun heartbeatInstance(
        name: String,
        body: ControlPlaneSignals?,
    ): ControlPlaneHeartbeatInstanceResponse {
        heartbeats += 1
        signals = body
        val answer = ControlPlaneHeartbeatInstanceResponse.Ok(
            ControlPlaneHeartbeat(draining = isDraining, locality = locality),
        )
        val refusal = ControlPlaneHeartbeatInstanceResponse.Forbidden(denied).takeIf { isUnavailable }
        val absence = ControlPlaneHeartbeatInstanceResponse.NotFound(missing).takeIf { stored == null }
        return refusal ?: absence ?: answer
    }

    override suspend fun drainInstance(name: String): ControlPlaneDrainInstanceResponse =
        ControlPlaneDrainInstanceResponse.Forbidden(denied)

    override suspend fun getInstance(name: String, minResourceVersion: Long?): ControlPlaneGetInstanceResponse {
        val found = stored ?: return ControlPlaneGetInstanceResponse.NotFound(missing)
        return ControlPlaneGetInstanceResponse.Ok(found)
    }

    override suspend fun deleteInstance(name: String, resourceVersion: Long?): ControlPlaneDeleteInstanceResponse {
        deletes += 1
        if (isUndeletable) return ControlPlaneDeleteInstanceResponse.Forbidden(denied)
        stored = null
        return ControlPlaneDeleteInstanceResponse.NoContent
    }

    override suspend fun listInstances(
        limit: Int?,
        `continue`: String?,
        minResourceVersion: Long?,
    ): ControlPlaneListInstancesResponse = ControlPlaneListInstancesResponse.Forbidden(denied)

    override suspend fun watchInstances(resourceVersion: Long?): ControlPlaneWatchInstancesResponse =
        ControlPlaneWatchInstancesResponse.Forbidden(denied)
}
