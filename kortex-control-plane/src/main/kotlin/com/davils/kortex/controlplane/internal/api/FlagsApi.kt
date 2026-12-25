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

import com.davils.kortex.controlplane.internal.registry.Kinds
import com.davils.kortex.network.api.controlplane.model.ControlPlaneFlag
import com.davils.kortex.network.api.controlplane.model.ControlPlaneFlagEvent
import com.davils.kortex.network.api.controlplane.model.ControlPlaneFlagList
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneDeleteFlagResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneGetFlagResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneListFlagsResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlanePutFlagResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneWatchFlagsResponse
import com.davils.kortex.network.api.controlplane.server.ControlPlaneFlagsService
import kotlinx.coroutines.flow.map

internal class FlagsApi(private val parts: suspend () -> Parts) : ControlPlaneFlagsService {
    override suspend fun listFlags(
        limit: Int?,
        `continue`: String?,
        minResourceVersion: Long?,
    ): ControlPlaneListFlagsResponse = listed(
        outcome = parts().flagDesk.list(limit, `continue`, minResourceVersion),
        ok = { found ->
            ControlPlaneListFlagsResponse.Ok(
                ControlPlaneFlagList(items = found.items, resourceVersion = found.revision, `continue` = found.next),
            )
        },
        forbidden = ControlPlaneListFlagsResponse::Forbidden,
        gone = ControlPlaneListFlagsResponse::Gone,
        unavailable = ControlPlaneListFlagsResponse::ServiceUnavailable,
    )

    override suspend fun watchFlags(resourceVersion: Long?): ControlPlaneWatchFlagsResponse = watched(
        outcome = parts().flagDesk.watch(resourceVersion),
        ok = { changes ->
            ControlPlaneWatchFlagsResponse.Ok(
                changes.map { change -> eventOf(Kinds.flags, change, ::ControlPlaneFlagEvent) },
            )
        },
        forbidden = ControlPlaneWatchFlagsResponse::Forbidden,
        tooMany = { error -> ControlPlaneWatchFlagsResponse.TooManyRequests(error, RETRY_SECONDS) },
        unavailable = ControlPlaneWatchFlagsResponse::ServiceUnavailable,
    )

    override suspend fun getFlag(name: String, minResourceVersion: Long?): ControlPlaneGetFlagResponse = got(
        outcome = parts().flagDesk.get(name, minResourceVersion),
        ok = ControlPlaneGetFlagResponse::Ok,
        forbidden = ControlPlaneGetFlagResponse::Forbidden,
        notFound = ControlPlaneGetFlagResponse::NotFound,
        unavailable = ControlPlaneGetFlagResponse::ServiceUnavailable,
    )

    override suspend fun putFlag(name: String, body: ControlPlaneFlag): ControlPlanePutFlagResponse = written(
        outcome = parts().flagDesk.put(name, body),
        ok = ControlPlanePutFlagResponse::Ok,
        writes = Writes(
            badRequest = ControlPlanePutFlagResponse::BadRequest,
            forbidden = ControlPlanePutFlagResponse::Forbidden,
            conflict = ControlPlanePutFlagResponse::Conflict,
            unavailable = ControlPlanePutFlagResponse::ServiceUnavailable,
        ),
    )

    override suspend fun deleteFlag(name: String, resourceVersion: Long?): ControlPlaneDeleteFlagResponse = deleted(
        outcome = parts().flagDesk.delete(name, resourceVersion),
        done = ControlPlaneDeleteFlagResponse.NoContent,
        deletes = Deletes(
            forbidden = ControlPlaneDeleteFlagResponse::Forbidden,
            notFound = ControlPlaneDeleteFlagResponse::NotFound,
            conflict = ControlPlaneDeleteFlagResponse::Conflict,
            unavailable = ControlPlaneDeleteFlagResponse::ServiceUnavailable,
        ),
    )
}
