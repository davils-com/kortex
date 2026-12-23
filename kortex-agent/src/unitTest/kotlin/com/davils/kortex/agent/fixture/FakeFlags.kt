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
import com.davils.kortex.network.api.controlplane.model.ControlPlaneFlag
import com.davils.kortex.network.api.controlplane.model.ControlPlaneFlagEvent
import com.davils.kortex.network.api.controlplane.model.ControlPlaneFlagList
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneDeleteFlagResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneGetFlagResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneListFlagsResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlanePutFlagResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneWatchFlagsResponse
import com.davils.kortex.network.api.controlplane.server.ControlPlaneFlagsService
import kotlinx.coroutines.flow.asFlow

private val refused: ControlPlaneError = ControlPlaneError(ControlPlaneErrorCode.DENIED)

internal class FakeFlags(
    private val flags: List<ControlPlaneFlag>,
    private val changes: List<ControlPlaneFlagEvent>,
) : ControlPlaneFlagsService {
    @Volatile
    var refusals: Int = 0

    override suspend fun listFlags(
        limit: Int?,
        `continue`: String?,
        minResourceVersion: Long?,
    ): ControlPlaneListFlagsResponse {
        refusals -= 1
        if (refusals >= 0) return ControlPlaneListFlagsResponse.Forbidden(refused)
        return ControlPlaneListFlagsResponse.Ok(
            ControlPlaneFlagList(items = flags, resourceVersion = FakeAccess.LISTED_VERSION),
        )
    }

    override suspend fun watchFlags(resourceVersion: Long?): ControlPlaneWatchFlagsResponse =
        ControlPlaneWatchFlagsResponse.Ok(changes.asFlow())

    override suspend fun deleteFlag(name: String, resourceVersion: Long?): ControlPlaneDeleteFlagResponse =
        ControlPlaneDeleteFlagResponse.Forbidden(refused)

    override suspend fun getFlag(name: String, minResourceVersion: Long?): ControlPlaneGetFlagResponse =
        ControlPlaneGetFlagResponse.Forbidden(refused)

    override suspend fun putFlag(name: String, body: ControlPlaneFlag): ControlPlanePutFlagResponse =
        ControlPlanePutFlagResponse.Forbidden(refused)
}
