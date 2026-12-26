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

package com.davils.kortex.controlplane.internal.federation

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.getOrNull
import com.davils.kore.core.outcome.map
import com.davils.kortex.controlplane.ControlPlaneFailure
import com.davils.kortex.controlplane.internal.api.Desk
import com.davils.kortex.controlplane.internal.api.Pages
import com.davils.kortex.controlplane.internal.cache.Cache
import com.davils.kortex.controlplane.internal.registry.Kinds
import com.davils.kortex.controlplane.internal.registry.Listed
import com.davils.kortex.controlplane.internal.registry.encoded
import com.davils.kortex.network.api.controlplane.model.ControlPlaneEndpointSlice
import com.davils.kortex.network.api.controlplane.model.ControlPlanePeering
import com.davils.kortex.network.api.controlplane.model.ControlPlaneSliceEndpoint
import com.davils.krypt.spiffe.SpiffeId
import com.davils.krypt.spiffe.TrustDomain
import kotlin.time.TimeSource

private const val SERVICE_SEGMENT: String = "service"

internal fun abroadOf(endpoint: ControlPlaneSliceEndpoint): ControlPlaneSliceEndpoint =
    endpoint.copy(ipc = null, host = null)

internal class Exports(
    private val own: TrustDomain,
    private val cell: String,
    private val peerings: Cache<ControlPlanePeering>,
    private val slices: Desk<ControlPlaneEndpointSlice>,
    timeSource: TimeSource.WithComparableMarks = TimeSource.Monotonic,
) {
    private val pages: Pages<ControlPlaneEndpointSlice> = Pages(
        nameOf = Kinds.endpointSlices.nameOf,
        sizeOf = { slice -> Kinds.endpointSlices.encoded(slice).size },
        timeSource = timeSource,
    )

    fun foreignOf(principal: String?): SpiffeId? {
        val id = principal?.let { text -> SpiffeId.parse(text).getOrNull() }
        return id?.takeUnless { found -> found.memberOf(own) }
    }

    suspend fun exported(
        id: SpiffeId,
        limit: Int? = null,
        token: String? = null,
    ): Outcome<Listed<ControlPlaneEndpointSlice>, ControlPlaneFailure> {
        val peering = peeringOf(id) ?: return Outcome.Failure(ControlPlaneFailure.Denied)
        val next = token?.let { place ->
            pages.next(token = place, limit = limit, scope = id.text) { revision ->
                slices.wholeAt(revision).map { listed -> offeredTo(peering, listed) }
            }
        }
        return next ?: slices.whole().map { listed ->
            pages.first(listed = offeredTo(peering, listed), limit = limit, scope = id.text)
        }
    }

    private fun offeredTo(
        peering: ControlPlanePeering,
        listed: Listed<ControlPlaneEndpointSlice>,
    ): Listed<ControlPlaneEndpointSlice> {
        val exported = peering.exports.orEmpty().toSet()
        val offered = listed.items.filter { slice -> slice.origin.cell == cell && slice.service in exported }
        val abroad = offered.map { slice -> slice.copy(endpoints = slice.endpoints.map(::abroadOf)) }
        return Listed(items = abroad, revision = listed.revision)
    }

    private fun peeringOf(id: SpiffeId): ControlPlanePeering? {
        val caller = id.segments.joinToString(separator = "/")
        val known = peerings.snapshot.items.values
        return known.firstOrNull { peering ->
            val expected = "$SERVICE_SEGMENT/${peering.identity ?: peering.controlPlane}"
            peering.trustDomain == id.trustDomain.name && caller == expected
        }
    }
}
