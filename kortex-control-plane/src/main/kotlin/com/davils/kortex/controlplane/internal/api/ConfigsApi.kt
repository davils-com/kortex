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
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.controlplane.ControlPlaneFailure
import com.davils.kortex.controlplane.internal.registry.Kinds
import com.davils.kortex.controlplane.internal.staged.stagedOf
import com.davils.kortex.network.api.controlplane.model.ControlPlaneConfig
import com.davils.kortex.network.api.controlplane.model.ControlPlaneConfigEvent
import com.davils.kortex.network.api.controlplane.model.ControlPlaneConfigList
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneDeleteConfigResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneGetConfigResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneListConfigsResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlanePutConfigResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneWatchConfigsResponse
import com.davils.kortex.network.api.controlplane.server.ControlPlaneConfigsService
import kotlinx.coroutines.flow.map

internal class ConfigsApi(private val parts: suspend () -> Parts) : ControlPlaneConfigsService {
    override suspend fun listConfigs(
        limit: Int?,
        `continue`: String?,
        minResourceVersion: Long?,
    ): ControlPlaneListConfigsResponse = listed(
        outcome = parts().configDesk.list(limit, `continue`, minResourceVersion),
        ok = { found ->
            ControlPlaneListConfigsResponse.Ok(
                ControlPlaneConfigList(items = found.items, resourceVersion = found.revision, `continue` = found.next),
            )
        },
        forbidden = ControlPlaneListConfigsResponse::Forbidden,
        gone = ControlPlaneListConfigsResponse::Gone,
        unavailable = ControlPlaneListConfigsResponse::ServiceUnavailable,
    )

    override suspend fun watchConfigs(resourceVersion: Long?): ControlPlaneWatchConfigsResponse = watched(
        outcome = parts().configDesk.watch(resourceVersion),
        ok = { changes ->
            ControlPlaneWatchConfigsResponse.Ok(
                changes.map { change -> eventOf(Kinds.configs, change, ::ControlPlaneConfigEvent) },
            )
        },
        forbidden = ControlPlaneWatchConfigsResponse::Forbidden,
        tooMany = { error -> ControlPlaneWatchConfigsResponse.TooManyRequests(error, RETRY_SECONDS) },
    )

    override suspend fun getConfig(name: String, minResourceVersion: Long?): ControlPlaneGetConfigResponse = got(
        outcome = parts().configDesk.get(name, minResourceVersion),
        ok = ControlPlaneGetConfigResponse::Ok,
        forbidden = ControlPlaneGetConfigResponse::Forbidden,
        notFound = ControlPlaneGetConfigResponse::NotFound,
        unavailable = ControlPlaneGetConfigResponse::ServiceUnavailable,
    )

    override suspend fun putConfig(name: String, body: ControlPlaneConfig): ControlPlanePutConfigResponse = written(
        outcome = staged(name, body),
        ok = ControlPlanePutConfigResponse::Ok,
        writes = Writes(
            badRequest = ControlPlanePutConfigResponse::BadRequest,
            forbidden = ControlPlanePutConfigResponse::Forbidden,
            conflict = ControlPlanePutConfigResponse::Conflict,
            unavailable = ControlPlanePutConfigResponse::ServiceUnavailable,
        ),
    )

    override suspend fun deleteConfig(name: String, resourceVersion: Long?): ControlPlaneDeleteConfigResponse = deleted(
        outcome = parts().configDesk.delete(name, resourceVersion),
        done = ControlPlaneDeleteConfigResponse.NoContent,
        deletes = Deletes(
            forbidden = ControlPlaneDeleteConfigResponse::Forbidden,
            notFound = ControlPlaneDeleteConfigResponse::NotFound,
            conflict = ControlPlaneDeleteConfigResponse::Conflict,
            unavailable = ControlPlaneDeleteConfigResponse::ServiceUnavailable,
        ),
    )

    private suspend fun staged(
        name: String,
        body: ControlPlaneConfig,
    ): Outcome<ControlPlaneConfig, ControlPlaneFailure> {
        val found = parts()
        val held = found.configs.get(name)
        val stored = held.getOrNull()?.resource
        return found.configDesk.put(name, stagedOf(body = body, stored = stored))
    }
}
