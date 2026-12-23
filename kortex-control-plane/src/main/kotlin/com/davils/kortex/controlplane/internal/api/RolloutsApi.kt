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

import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.controlplane.ControlPlaneFailure
import com.davils.kortex.controlplane.internal.registry.Kinds
import com.davils.kortex.controlplane.internal.rollout.abortedOf
import com.davils.kortex.controlplane.internal.rollout.isEnded
import com.davils.kortex.controlplane.internal.rollout.pausedOf
import com.davils.kortex.controlplane.internal.rollout.promotedOf
import com.davils.kortex.controlplane.internal.rollout.resumedOf
import com.davils.kortex.controlplane.internal.rollout.startOf
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRollout
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRolloutEvent
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRolloutList
import com.davils.kortex.network.api.controlplane.model.ControlPlaneVerb
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneAbortRolloutResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneDeleteRolloutResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneGetRolloutResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneListRolloutsResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlanePauseRolloutResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlanePromoteRolloutResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlanePutRolloutResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneResumeRolloutResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneWatchRolloutsResponse
import com.davils.kortex.network.api.controlplane.server.ControlPlaneRolloutsService
import kotlinx.coroutines.flow.map

internal class RolloutsApi(private val parts: suspend () -> Parts) : ControlPlaneRolloutsService {
    override suspend fun listRollouts(
        limit: Int?,
        `continue`: String?,
        minResourceVersion: Long?,
    ): ControlPlaneListRolloutsResponse = listed(
        outcome = parts().rolloutDesk.list(limit, `continue`, minResourceVersion),
        ok = { found ->
            ControlPlaneListRolloutsResponse.Ok(
                ControlPlaneRolloutList(items = found.items, resourceVersion = found.revision, `continue` = found.next),
            )
        },
        forbidden = ControlPlaneListRolloutsResponse::Forbidden,
        gone = ControlPlaneListRolloutsResponse::Gone,
        unavailable = ControlPlaneListRolloutsResponse::ServiceUnavailable,
    )

    override suspend fun watchRollouts(resourceVersion: Long?): ControlPlaneWatchRolloutsResponse = watched(
        outcome = parts().rolloutDesk.watch(resourceVersion),
        ok = { changes ->
            ControlPlaneWatchRolloutsResponse.Ok(
                changes.map { change -> eventOf(Kinds.rollouts, change, ::ControlPlaneRolloutEvent) },
            )
        },
        forbidden = ControlPlaneWatchRolloutsResponse::Forbidden,
        tooMany = { error -> ControlPlaneWatchRolloutsResponse.TooManyRequests(error, RETRY_SECONDS) },
    )

    override suspend fun getRollout(name: String, minResourceVersion: Long?): ControlPlaneGetRolloutResponse = got(
        outcome = parts().rolloutDesk.get(name, minResourceVersion),
        ok = ControlPlaneGetRolloutResponse::Ok,
        forbidden = ControlPlaneGetRolloutResponse::Forbidden,
        notFound = ControlPlaneGetRolloutResponse::NotFound,
        unavailable = ControlPlaneGetRolloutResponse::ServiceUnavailable,
    )

    override suspend fun putRollout(name: String, body: ControlPlaneRollout): ControlPlanePutRolloutResponse = written(
        outcome = parts().rolloutDesk.put(name, governed(name, body)),
        ok = ControlPlanePutRolloutResponse::Ok,
        writes = Writes(
            badRequest = ControlPlanePutRolloutResponse::BadRequest,
            forbidden = ControlPlanePutRolloutResponse::Forbidden,
            conflict = ControlPlanePutRolloutResponse::Conflict,
            unavailable = ControlPlanePutRolloutResponse::ServiceUnavailable,
        ),
    )

    override suspend fun deleteRollout(name: String, resourceVersion: Long?): ControlPlaneDeleteRolloutResponse =
        deleted(
            outcome = parts().rolloutDesk.delete(name = name, version = resourceVersion, isRemovable = ::isEnded),
            done = ControlPlaneDeleteRolloutResponse.NoContent,
            deletes = Deletes(
                forbidden = ControlPlaneDeleteRolloutResponse::Forbidden,
                notFound = ControlPlaneDeleteRolloutResponse::NotFound,
                conflict = ControlPlaneDeleteRolloutResponse::Conflict,
                unavailable = ControlPlaneDeleteRolloutResponse::ServiceUnavailable,
            ),
        )

    private suspend fun governed(name: String, body: ControlPlaneRollout): ControlPlaneRollout {
        val found = parts().rollouts.get(name)
        val status = found.getOrNull()?.run { resource.status } ?: startOf(body)
        return body.copy(status = status)
    }

    override suspend fun pauseRollout(name: String): ControlPlanePauseRolloutResponse = answer(
        outcome = parts().rolloutDesk.changed(name = name, verb = ControlPlaneVerb.PAUSE, change = ::pausedOf),
        ok = ControlPlanePauseRolloutResponse::Ok,
        refusals = mapOf(
            ControlPlaneFailure.Denied to ControlPlanePauseRolloutResponse::Forbidden,
            ControlPlaneFailure.Missing to ControlPlanePauseRolloutResponse::NotFound,
            ControlPlaneFailure.Conflict to ControlPlanePauseRolloutResponse::Conflict,
        ),
        fallback = ControlPlanePauseRolloutResponse::ServiceUnavailable,
    )

    override suspend fun resumeRollout(name: String): ControlPlaneResumeRolloutResponse = answer(
        outcome = parts().rolloutDesk.changed(name = name, verb = ControlPlaneVerb.RESUME, change = ::resumedOf),
        ok = ControlPlaneResumeRolloutResponse::Ok,
        refusals = mapOf(
            ControlPlaneFailure.Denied to ControlPlaneResumeRolloutResponse::Forbidden,
            ControlPlaneFailure.Missing to ControlPlaneResumeRolloutResponse::NotFound,
            ControlPlaneFailure.Conflict to ControlPlaneResumeRolloutResponse::Conflict,
        ),
        fallback = ControlPlaneResumeRolloutResponse::ServiceUnavailable,
    )

    override suspend fun abortRollout(name: String): ControlPlaneAbortRolloutResponse = answer(
        outcome = parts().rolloutDesk.changed(name = name, verb = ControlPlaneVerb.ABORT, change = ::abortedOf),
        ok = ControlPlaneAbortRolloutResponse::Ok,
        refusals = mapOf(
            ControlPlaneFailure.Denied to ControlPlaneAbortRolloutResponse::Forbidden,
            ControlPlaneFailure.Missing to ControlPlaneAbortRolloutResponse::NotFound,
            ControlPlaneFailure.Conflict to ControlPlaneAbortRolloutResponse::Conflict,
        ),
        fallback = ControlPlaneAbortRolloutResponse::ServiceUnavailable,
    )

    override suspend fun promoteRollout(name: String): ControlPlanePromoteRolloutResponse = answer(
        outcome = parts().rolloutDesk.changed(name = name, verb = ControlPlaneVerb.PROMOTE, change = ::promotedOf),
        ok = ControlPlanePromoteRolloutResponse::Ok,
        refusals = mapOf(
            ControlPlaneFailure.Denied to ControlPlanePromoteRolloutResponse::Forbidden,
            ControlPlaneFailure.Missing to ControlPlanePromoteRolloutResponse::NotFound,
            ControlPlaneFailure.Conflict to ControlPlanePromoteRolloutResponse::Conflict,
        ),
        fallback = ControlPlanePromoteRolloutResponse::ServiceUnavailable,
    )
}
