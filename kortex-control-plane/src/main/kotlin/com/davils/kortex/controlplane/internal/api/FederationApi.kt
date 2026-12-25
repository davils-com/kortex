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
import com.davils.kortex.controlplane.ControlPlaneFailure
import com.davils.kortex.controlplane.internal.registry.Kinds
import com.davils.kortex.network.api.controlplane.model.ControlPlanePeering
import com.davils.kortex.network.api.controlplane.model.ControlPlanePeeringEvent
import com.davils.kortex.network.api.controlplane.model.ControlPlanePeeringList
import com.davils.kortex.network.api.controlplane.model.ControlPlaneTrustBundle
import com.davils.kortex.network.api.controlplane.model.ControlPlaneTrustBundleEvent
import com.davils.kortex.network.api.controlplane.model.ControlPlaneTrustBundleList
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneDeletePeeringResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneDeleteTrustBundleResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneGetPeeringResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneGetTrustBundleResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneListPeeringsResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneListTrustBundlesResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlanePutPeeringResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlanePutTrustBundleResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneWatchPeeringsResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneWatchTrustBundlesResponse
import com.davils.kortex.network.api.controlplane.server.ControlPlaneFederationService
import kotlinx.coroutines.flow.map

internal class FederationApi(private val parts: suspend () -> Parts) : ControlPlaneFederationService {
    override suspend fun listTrustBundles(
        limit: Int?,
        `continue`: String?,
        minResourceVersion: Long?,
    ): ControlPlaneListTrustBundlesResponse = listed(
        outcome = parts().bundleDesk.list(limit, `continue`, minResourceVersion),
        ok = { found ->
            ControlPlaneListTrustBundlesResponse.Ok(
                ControlPlaneTrustBundleList(
                    items = found.items,
                    resourceVersion = found.revision,
                    `continue` = found.next,
                ),
            )
        },
        forbidden = ControlPlaneListTrustBundlesResponse::Forbidden,
        gone = ControlPlaneListTrustBundlesResponse::Gone,
        unavailable = ControlPlaneListTrustBundlesResponse::ServiceUnavailable,
    )

    override suspend fun watchTrustBundles(resourceVersion: Long?): ControlPlaneWatchTrustBundlesResponse = watched(
        outcome = parts().bundleDesk.watch(resourceVersion),
        ok = { changes ->
            ControlPlaneWatchTrustBundlesResponse.Ok(
                changes.map { change -> eventOf(Kinds.trustBundles, change, ::ControlPlaneTrustBundleEvent) },
            )
        },
        forbidden = ControlPlaneWatchTrustBundlesResponse::Forbidden,
        tooMany = { error -> ControlPlaneWatchTrustBundlesResponse.TooManyRequests(error, RETRY_SECONDS) },
        unavailable = ControlPlaneWatchTrustBundlesResponse::ServiceUnavailable,
    )

    override suspend fun getTrustBundle(name: String, minResourceVersion: Long?): ControlPlaneGetTrustBundleResponse =
        got(
            outcome = parts().bundleDesk.get(name, minResourceVersion),
            ok = ControlPlaneGetTrustBundleResponse::Ok,
            forbidden = ControlPlaneGetTrustBundleResponse::Forbidden,
            notFound = ControlPlaneGetTrustBundleResponse::NotFound,
            unavailable = ControlPlaneGetTrustBundleResponse::ServiceUnavailable,
        )

    override suspend fun putTrustBundle(
        name: String,
        body: ControlPlaneTrustBundle,
    ): ControlPlanePutTrustBundleResponse = written(
        outcome = checked(name, body),
        ok = ControlPlanePutTrustBundleResponse::Ok,
        writes = Writes(
            badRequest = ControlPlanePutTrustBundleResponse::BadRequest,
            forbidden = ControlPlanePutTrustBundleResponse::Forbidden,
            conflict = ControlPlanePutTrustBundleResponse::Conflict,
            unavailable = ControlPlanePutTrustBundleResponse::ServiceUnavailable,
        ),
    )

    override suspend fun deleteTrustBundle(
        name: String,
        resourceVersion: Long?,
    ): ControlPlaneDeleteTrustBundleResponse = deleted(
        outcome = parts().bundleDesk.delete(name, resourceVersion),
        done = ControlPlaneDeleteTrustBundleResponse.NoContent,
        deletes = Deletes(
            forbidden = ControlPlaneDeleteTrustBundleResponse::Forbidden,
            notFound = ControlPlaneDeleteTrustBundleResponse::NotFound,
            conflict = ControlPlaneDeleteTrustBundleResponse::Conflict,
            unavailable = ControlPlaneDeleteTrustBundleResponse::ServiceUnavailable,
        ),
    )

    private suspend fun checked(
        name: String,
        body: ControlPlaneTrustBundle,
    ): Outcome<ControlPlaneTrustBundle, ControlPlaneFailure> {
        val found = parts()
        return found.bundleDesk.replaced(name, body) { stored ->
            val isAccepted = found.federation?.isAccepted(bundle = body, stored = stored) == true
            Outcome.Success(body).takeIf { isAccepted } ?: Outcome.Failure(ControlPlaneFailure.Invalid)
        }
    }

    override suspend fun listPeerings(
        limit: Int?,
        `continue`: String?,
        minResourceVersion: Long?,
    ): ControlPlaneListPeeringsResponse = listed(
        outcome = parts().peeringDesk.list(limit, `continue`, minResourceVersion),
        ok = { found ->
            ControlPlaneListPeeringsResponse.Ok(
                ControlPlanePeeringList(items = found.items, resourceVersion = found.revision, `continue` = found.next),
            )
        },
        forbidden = ControlPlaneListPeeringsResponse::Forbidden,
        gone = ControlPlaneListPeeringsResponse::Gone,
        unavailable = ControlPlaneListPeeringsResponse::ServiceUnavailable,
    )

    override suspend fun watchPeerings(resourceVersion: Long?): ControlPlaneWatchPeeringsResponse = watched(
        outcome = parts().peeringDesk.watch(resourceVersion),
        ok = { changes ->
            ControlPlaneWatchPeeringsResponse.Ok(
                changes.map { change -> eventOf(Kinds.peerings, change, ::ControlPlanePeeringEvent) },
            )
        },
        forbidden = ControlPlaneWatchPeeringsResponse::Forbidden,
        tooMany = { error -> ControlPlaneWatchPeeringsResponse.TooManyRequests(error, RETRY_SECONDS) },
        unavailable = ControlPlaneWatchPeeringsResponse::ServiceUnavailable,
    )

    override suspend fun getPeering(name: String, minResourceVersion: Long?): ControlPlaneGetPeeringResponse = got(
        outcome = parts().peeringDesk.get(name, minResourceVersion),
        ok = ControlPlaneGetPeeringResponse::Ok,
        forbidden = ControlPlaneGetPeeringResponse::Forbidden,
        notFound = ControlPlaneGetPeeringResponse::NotFound,
        unavailable = ControlPlaneGetPeeringResponse::ServiceUnavailable,
    )

    override suspend fun putPeering(name: String, body: ControlPlanePeering): ControlPlanePutPeeringResponse = written(
        outcome = parts().run {
            peeringDesk.put(name, body) { peering -> peering.cell != locality.cell }
        },
        ok = ControlPlanePutPeeringResponse::Ok,
        writes = Writes(
            badRequest = ControlPlanePutPeeringResponse::BadRequest,
            forbidden = ControlPlanePutPeeringResponse::Forbidden,
            conflict = ControlPlanePutPeeringResponse::Conflict,
            unavailable = ControlPlanePutPeeringResponse::ServiceUnavailable,
        ),
    )

    override suspend fun deletePeering(name: String, resourceVersion: Long?): ControlPlaneDeletePeeringResponse =
        deleted(
            outcome = parts().peeringDesk.delete(name, resourceVersion),
            done = ControlPlaneDeletePeeringResponse.NoContent,
            deletes = Deletes(
                forbidden = ControlPlaneDeletePeeringResponse::Forbidden,
                notFound = ControlPlaneDeletePeeringResponse::NotFound,
                conflict = ControlPlaneDeletePeeringResponse::Conflict,
                unavailable = ControlPlaneDeletePeeringResponse::ServiceUnavailable,
            ),
        )
}
