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

import com.davils.kortex.network.api.controlplane.model.ControlPlaneEndpointSlice
import com.davils.kortex.network.api.controlplane.model.ControlPlaneEndpointSliceEvent
import com.davils.kortex.network.api.controlplane.model.ControlPlaneEndpointSliceList
import com.davils.kortex.network.api.controlplane.model.ControlPlaneError
import com.davils.kortex.network.api.controlplane.model.ControlPlaneErrorCode
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneGetEndpointSliceResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneListEndpointSlicesResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneWatchEndpointSlicesResponse
import com.davils.kortex.network.api.controlplane.server.ControlPlaneEndpointsService
import kotlinx.coroutines.flow.asFlow

private val unavailable: ControlPlaneError = ControlPlaneError(ControlPlaneErrorCode.UNAVAILABLE)

internal class FakeEndpoints(
    private val slices: List<ControlPlaneEndpointSlice>,
    private val changes: List<ControlPlaneEndpointSliceEvent>,
) : ControlPlaneEndpointsService {
    @Volatile
    var refusals: Int = 0

    @Volatile
    var watchedAfter: Long? = null

    override suspend fun listEndpointSlices(
        limit: Int?,
        `continue`: String?,
        minResourceVersion: Long?,
    ): ControlPlaneListEndpointSlicesResponse {
        refusals -= 1
        if (refusals >= 0) return ControlPlaneListEndpointSlicesResponse.ServiceUnavailable(unavailable)
        return ControlPlaneListEndpointSlicesResponse.Ok(
            ControlPlaneEndpointSliceList(items = slices, resourceVersion = LISTED_VERSION),
        )
    }

    override suspend fun watchEndpointSlices(resourceVersion: Long?): ControlPlaneWatchEndpointSlicesResponse {
        watchedAfter = resourceVersion
        return ControlPlaneWatchEndpointSlicesResponse.Ok(changes.asFlow())
    }

    override suspend fun getEndpointSlice(
        name: String,
        minResourceVersion: Long?,
    ): ControlPlaneGetEndpointSliceResponse = ControlPlaneGetEndpointSliceResponse.ServiceUnavailable(unavailable)

    companion object {
        const val LISTED_VERSION: Long = 7L
    }
}
