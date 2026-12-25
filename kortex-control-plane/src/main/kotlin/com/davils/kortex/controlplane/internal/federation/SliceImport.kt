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
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kortex.controlplane.ControlPlaneEvent
import com.davils.kortex.controlplane.ControlPlaneFailure
import com.davils.kortex.controlplane.internal.api.Parts
import com.davils.kortex.controlplane.internal.registry.Fence
import com.davils.kortex.network.api.controlplane.model.ControlPlaneEndpointSlice
import com.davils.kortex.network.api.controlplane.model.ControlPlanePeering
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

internal class SliceImport(
    private val parts: Parts,
    private val peers: Peers,
    private val clock: Clock,
    private val timeSource: TimeSource.WithComparableMarks,
) {
    suspend fun imported(peering: ControlPlanePeering, status: PeerStatus, share: FederationLimits, fence: Fence) {
        val answer = offeredWithin(share.patience) { peers.slicesOf(peering) }
        val offered = answer?.filter { slice -> slice.origin.cell == peering.cell }
        val isOfCell = offered != null && (offered.isNotEmpty() || answer.isEmpty())
        val held = checkNotNull(parts.foreignSlices()) { "The endpoint slices could not be read" }
        val known = held.filter { slice -> slice.origin.cell == peering.cell }
        val taken = offered?.takeIf { isOfCell }
        val plan = taken?.let { found -> importPlanOf(peering = peering, offered = found, held = known, share = share) }
        status.isAsked = true
        if (plan == null) lost(peering = peering, status = status, held = known, fence = fence)
        plan?.let { found -> connected(peering = peering, status = status, plan = found, fence = fence) }
    }

    private suspend fun connected(peering: ControlPlanePeering, status: PeerStatus, plan: ImportPlan, fence: Fence) {
        status.heard = timeSource.markNow()
        val isNew = !status.isConnected
        status.isConnected = true
        if (isNew) parts.report(ControlPlaneEvent.PeerConnected(peering.cell))
        val isNewlyLimited = plan.isLimited && !status.isLimited
        status.isLimited = plan.isLimited
        if (isNewlyLimited) parts.report(ControlPlaneEvent.PeerImportLimited(peering.cell))
        written(plan.written, fence)
        dropped(plan.dropped, fence)
    }

    private suspend fun lost(
        peering: ControlPlanePeering,
        status: PeerStatus,
        held: List<ControlPlaneEndpointSlice>,
        fence: Fence,
    ) {
        val isNew = status.isConnected
        status.isConnected = false
        if (isNew) parts.report(ControlPlaneEvent.PeerLost(peering.cell))
        val since = status.heard ?: timeSource.markNow()
        status.heard = since
        val silence = since.elapsedNow()
        val ttl = (peering.importTtlSeconds ?: DEFAULT_TTL_SECONDS).seconds
        val staleSince = (clock.now() - silence).toEpochMilliseconds()
        val fresh = held.filter { slice -> slice.endpoints.any { endpoint -> !endpoint.conditions.stale } }
        val aged = fresh.takeIf { silence >= ttl / 2 && silence < ttl }.orEmpty()
        written(aged.map { slice -> staleOf(slice, staleSince) }, fence)
        dropped(held.takeIf { silence >= ttl }.orEmpty(), fence)
    }

    private fun staleOf(slice: ControlPlaneEndpointSlice, since: Long): ControlPlaneEndpointSlice {
        val stale = slice.endpoints.map { endpoint ->
            endpoint.copy(conditions = endpoint.conditions.copy(stale = true, staleSince = since))
        }
        return slice.copy(endpoints = stale)
    }

    private suspend fun written(slices: List<ControlPlaneEndpointSlice>, fence: Fence) {
        val puts = slices.map { slice -> parts.endpointSlices.put(resource = slice, fence = fence) }
        check(puts.all { put -> put is Outcome.Success }) { "An imported endpoint slice could not be written" }
    }

    private suspend fun dropped(slices: List<ControlPlaneEndpointSlice>, fence: Fence) {
        val failures = slices.mapNotNull { slice -> parts.removed(slice, fence).failureOrNull() }
        check(failures.all { failure -> failure == ControlPlaneFailure.Missing }) {
            "An imported endpoint slice could not be removed"
        }
    }

    private companion object {
        private const val DEFAULT_TTL_SECONDS: Int = 300
    }
}
