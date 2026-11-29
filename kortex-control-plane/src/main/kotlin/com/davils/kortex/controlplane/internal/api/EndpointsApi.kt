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

import com.davils.kortex.controlplane.api.model.ControlPlaneEndpointSliceEvent
import com.davils.kortex.controlplane.api.model.ControlPlaneEndpointSliceList
import com.davils.kortex.controlplane.api.operation.ControlPlaneGetEndpointSliceResponse
import com.davils.kortex.controlplane.api.operation.ControlPlaneListEndpointSlicesResponse
import com.davils.kortex.controlplane.api.operation.ControlPlaneWatchEndpointSlicesResponse
import com.davils.kortex.controlplane.api.server.ControlPlaneEndpointsService
import com.davils.kortex.controlplane.internal.registry.Kinds
import kotlinx.coroutines.flow.map

internal class EndpointsApi(private val parts: suspend () -> Parts) : ControlPlaneEndpointsService {
    override suspend fun listEndpointSlices(): ControlPlaneListEndpointSlicesResponse = listed(
        outcome = parts().sliceDesk.list(),
        ok = { found ->
            ControlPlaneListEndpointSlicesResponse.Ok(
                ControlPlaneEndpointSliceList(items = found.items, resourceVersion = found.revision),
            )
        },
        forbidden = ControlPlaneListEndpointSlicesResponse::Forbidden,
        unavailable = ControlPlaneListEndpointSlicesResponse::ServiceUnavailable,
    )

    override suspend fun watchEndpointSlices(resourceVersion: Long?): ControlPlaneWatchEndpointSlicesResponse = watched(
        outcome = parts().sliceDesk.watch(resourceVersion),
        ok = { changes ->
            ControlPlaneWatchEndpointSlicesResponse.Ok(
                changes.map { change -> eventOf(Kinds.endpointSlices, change, ::ControlPlaneEndpointSliceEvent) },
            )
        },
        forbidden = ControlPlaneWatchEndpointSlicesResponse::Forbidden,
    )

    override suspend fun getEndpointSlice(name: String): ControlPlaneGetEndpointSliceResponse = got(
        outcome = parts().sliceDesk.get(name),
        ok = ControlPlaneGetEndpointSliceResponse::Ok,
        forbidden = ControlPlaneGetEndpointSliceResponse::Forbidden,
        notFound = ControlPlaneGetEndpointSliceResponse::NotFound,
        unavailable = ControlPlaneGetEndpointSliceResponse::ServiceUnavailable,
    )
}
