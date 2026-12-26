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

import com.davils.kortex.controlplane.internal.fleet.governed
import com.davils.kortex.controlplane.internal.registry.Kinds
import com.davils.kortex.network.api.controlplane.model.ControlPlaneFleet
import com.davils.kortex.network.api.controlplane.model.ControlPlaneFleetEvent
import com.davils.kortex.network.api.controlplane.model.ControlPlaneFleetList
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneDeleteFleetResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneGetFleetResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneListFleetsResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlanePutFleetResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneWatchFleetsResponse
import com.davils.kortex.network.api.controlplane.server.ControlPlaneFleetsService
import kotlinx.coroutines.flow.map

internal class FleetsApi(private val parts: suspend () -> Parts) : ControlPlaneFleetsService {
    override suspend fun listFleets(
        limit: Int?,
        `continue`: String?,
        minResourceVersion: Long?,
    ): ControlPlaneListFleetsResponse = listed(
        outcome = parts().fleetDesk.list(limit, `continue`, minResourceVersion),
        ok = { found ->
            ControlPlaneListFleetsResponse.Ok(
                ControlPlaneFleetList(items = found.items, resourceVersion = found.revision, `continue` = found.next),
            )
        },
        forbidden = ControlPlaneListFleetsResponse::Forbidden,
        gone = ControlPlaneListFleetsResponse::Gone,
        unavailable = ControlPlaneListFleetsResponse::ServiceUnavailable,
    )

    override suspend fun watchFleets(resourceVersion: Long?): ControlPlaneWatchFleetsResponse = watched(
        outcome = parts().fleetDesk.watch(resourceVersion),
        ok = { changes ->
            ControlPlaneWatchFleetsResponse.Ok(
                changes.map { change -> eventOf(Kinds.fleets, change, ::ControlPlaneFleetEvent) },
            )
        },
        forbidden = ControlPlaneWatchFleetsResponse::Forbidden,
        tooMany = { error -> ControlPlaneWatchFleetsResponse.TooManyRequests(error, RETRY_SECONDS) },
        unavailable = ControlPlaneWatchFleetsResponse::ServiceUnavailable,
    )

    override suspend fun getFleet(name: String, minResourceVersion: Long?): ControlPlaneGetFleetResponse = got(
        outcome = parts().fleetDesk.get(name, minResourceVersion),
        ok = ControlPlaneGetFleetResponse::Ok,
        forbidden = ControlPlaneGetFleetResponse::Forbidden,
        notFound = ControlPlaneGetFleetResponse::NotFound,
        unavailable = ControlPlaneGetFleetResponse::ServiceUnavailable,
    )

    override suspend fun putFleet(name: String, body: ControlPlaneFleet): ControlPlanePutFleetResponse = written(
        outcome = parts().fleetDesk.replaced(name, body) { stored -> governed(body, stored) },
        ok = ControlPlanePutFleetResponse::Ok,
        writes = Writes(
            badRequest = ControlPlanePutFleetResponse::BadRequest,
            forbidden = ControlPlanePutFleetResponse::Forbidden,
            conflict = ControlPlanePutFleetResponse::Conflict,
            unavailable = ControlPlanePutFleetResponse::ServiceUnavailable,
        ),
    )

    override suspend fun deleteFleet(name: String, resourceVersion: Long?): ControlPlaneDeleteFleetResponse = deleted(
        outcome = parts().fleetDesk.delete(name, resourceVersion),
        done = ControlPlaneDeleteFleetResponse.NoContent,
        deletes = Deletes(
            forbidden = ControlPlaneDeleteFleetResponse::Forbidden,
            notFound = ControlPlaneDeleteFleetResponse::NotFound,
            conflict = ControlPlaneDeleteFleetResponse::Conflict,
            unavailable = ControlPlaneDeleteFleetResponse::ServiceUnavailable,
        ),
    )
}
