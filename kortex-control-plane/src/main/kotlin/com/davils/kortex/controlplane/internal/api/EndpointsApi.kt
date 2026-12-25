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
import com.davils.kortex.controlplane.ControlPlaneFailure
import com.davils.kortex.controlplane.internal.registry.Kinds
import com.davils.kortex.controlplane.internal.registry.Listed
import com.davils.kortex.network.api.controlplane.model.ControlPlaneEndpointSlice
import com.davils.kortex.network.api.controlplane.model.ControlPlaneEndpointSliceEvent
import com.davils.kortex.network.api.controlplane.model.ControlPlaneEndpointSliceList
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneGetEndpointSliceResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneListEndpointSlicesResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneWatchEndpointSlicesResponse
import com.davils.kortex.network.api.controlplane.server.ControlPlaneEndpointsService
import kotlinx.coroutines.flow.map

internal class EndpointsApi(private val parts: suspend () -> Parts) : ControlPlaneEndpointsService {
    override suspend fun listEndpointSlices(
        limit: Int?,
        `continue`: String?,
        minResourceVersion: Long?,
    ): ControlPlaneListEndpointSlicesResponse = listed(
        outcome = sliced(found = parts(), limit = limit, token = `continue`, minVersion = minResourceVersion),
        ok = { found ->
            ControlPlaneListEndpointSlicesResponse.Ok(
                ControlPlaneEndpointSliceList(
                    items = found.items,
                    resourceVersion = found.revision,
                    `continue` = found.next,
                ),
            )
        },
        forbidden = ControlPlaneListEndpointSlicesResponse::Forbidden,
        gone = ControlPlaneListEndpointSlicesResponse::Gone,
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
        tooMany = { error -> ControlPlaneWatchEndpointSlicesResponse.TooManyRequests(error, RETRY_SECONDS) },
        unavailable = ControlPlaneWatchEndpointSlicesResponse::ServiceUnavailable,
    )

    override suspend fun getEndpointSlice(
        name: String,
        minResourceVersion: Long?,
    ): ControlPlaneGetEndpointSliceResponse = got(
        outcome = parts().sliceDesk.get(name, minResourceVersion),
        ok = ControlPlaneGetEndpointSliceResponse::Ok,
        forbidden = ControlPlaneGetEndpointSliceResponse::Forbidden,
        notFound = ControlPlaneGetEndpointSliceResponse::NotFound,
        unavailable = ControlPlaneGetEndpointSliceResponse::ServiceUnavailable,
    )

    private suspend fun sliced(
        found: Parts,
        limit: Int?,
        token: String?,
        minVersion: Long?,
    ): Outcome<Listed<ControlPlaneEndpointSlice>, ControlPlaneFailure> {
        val desk = found.sliceDesk
        val foreign = found.exports.foreignOf(currentPrincipal()?.id) ?: return desk.list(limit, token, minVersion)
        return found.exports.exported(id = foreign, limit = limit, token = token)
    }
}
