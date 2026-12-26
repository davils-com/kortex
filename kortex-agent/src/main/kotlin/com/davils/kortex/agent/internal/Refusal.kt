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

package com.davils.kortex.agent.internal

import com.davils.kortex.network.api.controlplane.operation.ControlPlaneDeleteInstanceResult
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneHeartbeatInstanceResult
import com.davils.kortex.network.api.controlplane.operation.ControlPlanePutInstanceResult

private const val BAD_REQUEST: Int = 400
private const val FORBIDDEN: Int = 403
private const val UNAVAILABLE: Int = 503
private const val UNEXPECTED: String = "unexpected"
private const val MALFORMED: String = "malformed"

internal data class Refusal(val status: Int, val code: String) {
    val isDefinitive: Boolean get() = status == BAD_REQUEST || status == FORBIDDEN
}

internal fun refusalOf(result: ControlPlanePutInstanceResult): Refusal? = when (result) {
    is ControlPlanePutInstanceResult.BadRequest -> Refusal(BAD_REQUEST, result.body.code.toString())
    is ControlPlanePutInstanceResult.Forbidden -> Refusal(FORBIDDEN, result.body.code.toString())
    is ControlPlanePutInstanceResult.ServiceUnavailable -> Refusal(UNAVAILABLE, result.body.code.toString())
    is ControlPlanePutInstanceResult.Unexpected -> Refusal(result.status, UNEXPECTED)
    is ControlPlanePutInstanceResult.Malformed -> Refusal(result.status, MALFORMED)
    is ControlPlanePutInstanceResult.Ok, is ControlPlanePutInstanceResult.Conflict -> null
    is ControlPlanePutInstanceResult.Failed -> null
}

internal fun refusalOf(result: ControlPlaneHeartbeatInstanceResult): Refusal? = when (result) {
    is ControlPlaneHeartbeatInstanceResult.Forbidden -> Refusal(FORBIDDEN, result.body.code.toString())
    is ControlPlaneHeartbeatInstanceResult.ServiceUnavailable -> Refusal(UNAVAILABLE, result.body.code.toString())
    is ControlPlaneHeartbeatInstanceResult.Unexpected -> Refusal(result.status, UNEXPECTED)
    is ControlPlaneHeartbeatInstanceResult.Malformed -> Refusal(result.status, MALFORMED)
    is ControlPlaneHeartbeatInstanceResult.Ok, is ControlPlaneHeartbeatInstanceResult.NotFound -> null
    is ControlPlaneHeartbeatInstanceResult.Failed -> null
}

internal fun isRemoved(result: ControlPlaneDeleteInstanceResult): Boolean =
    result is ControlPlaneDeleteInstanceResult.NoContent || result is ControlPlaneDeleteInstanceResult.NotFound
