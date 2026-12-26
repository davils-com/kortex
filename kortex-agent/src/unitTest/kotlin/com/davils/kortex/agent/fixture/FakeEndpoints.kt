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
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onCompletion

private val exhausted: ControlPlaneError = ControlPlaneError(ControlPlaneErrorCode.EXHAUSTED)
private val unavailable: ControlPlaneError = ControlPlaneError(ControlPlaneErrorCode.UNAVAILABLE)

internal class FakeEndpoints(
    private val slices: List<ControlPlaneEndpointSlice>,
    private val changes: List<ControlPlaneEndpointSliceEvent>,
) : ControlPlaneEndpointsService {
    @Volatile
    var refusals: Int = 0

    @Volatile
    var isPaged: Boolean = false

    @Volatile
    var watchedAfter: Long? = null

    @Volatile
    var lists: Int = 0

    @Volatile
    var watchesToRefuse: Int = 0

    @Volatile
    var isBreaking: Boolean = false

    override suspend fun listEndpointSlices(
        limit: Int?,
        `continue`: String?,
        minResourceVersion: Long?,
    ): ControlPlaneListEndpointSlicesResponse {
        lists += 1
        refusals -= 1
        if (refusals >= 0) return ControlPlaneListEndpointSlicesResponse.ServiceUnavailable(unavailable)
        val index = `continue`?.toInt() ?: 0
        val next = (index + 1).takeIf { found -> isPaged && found < slices.size }
        val items = slices.takeUnless { isPaged } ?: listOf(slices[index])
        return ControlPlaneListEndpointSlicesResponse.Ok(
            ControlPlaneEndpointSliceList(
                items = items,
                resourceVersion = LISTED_VERSION + index,
                `continue` = next?.toString(),
            ),
        )
    }

    override suspend fun watchEndpointSlices(resourceVersion: Long?): ControlPlaneWatchEndpointSlicesResponse {
        watchedAfter = resourceVersion
        watchesToRefuse -= 1
        if (watchesToRefuse >= 0) {
            return ControlPlaneWatchEndpointSlicesResponse.TooManyRequests(exhausted, RETRY_AFTER_SECONDS)
        }
        val broken = flow<Nothing> { error("the connection broke") }.takeIf { isBreaking } ?: emptyFlow()
        return ControlPlaneWatchEndpointSlicesResponse.Ok(changes.asFlow().onCompletion { emitAll(broken) })
    }

    override suspend fun getEndpointSlice(
        name: String,
        minResourceVersion: Long?,
    ): ControlPlaneGetEndpointSliceResponse = ControlPlaneGetEndpointSliceResponse.ServiceUnavailable(unavailable)

    companion object {
        const val LISTED_VERSION: Long = 7L
        const val RETRY_AFTER_SECONDS: Long = 5L
    }
}
