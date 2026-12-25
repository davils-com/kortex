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

@file:OptIn(ExperimentalAtomicApi::class)

package com.davils.kortex.controlplane.internal.federation

import com.davils.kollect.core.health.Health
import com.davils.kollect.core.health.ReasonCode
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.controlplane.internal.api.Parts
import com.davils.kortex.controlplane.internal.controller.Faults
import com.davils.kortex.controlplane.internal.registry.Fence
import com.davils.kortex.network.api.controlplane.model.ControlPlaneEndpointSlice
import com.davils.kortex.network.api.controlplane.model.ControlPlanePeering
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.time.Clock
import kotlin.time.ComparableTimeMark
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeSource

internal class FederationController(
    private val parts: Parts,
    peers: Peers?,
    clock: Clock,
    private val timeSource: TimeSource.WithComparableMarks = TimeSource.Monotonic,
    private val limits: FederationLimits = FederationLimits(),
    private val faults: Faults = Faults(parts.report),
) {
    private val isFederated: Boolean = parts.federation?.isFederated == true
    private val trust: TrustExchange = TrustExchange(parts = parts, peers = peers, patience = limits.patience)
    private val imports: SliceImport? = peers?.takeIf { isFederated }?.let { found ->
        SliceImport(parts = parts, peers = found, clock = clock, timeSource = timeSource)
    }
    private val running: ConcurrentHashMap<String, Job> = ConcurrentHashMap()
    private val statuses: ConcurrentHashMap<String, PeerStatus> = ConcurrentHashMap()
    private val ticked: AtomicReference<ComparableTimeMark?> = AtomicReference(null)

    fun health(): Health {
        val peerings = peerings()
        val bundles = parts.bundleCache.snapshot
        val trusted = bundles.items.values
            .map { bundle -> bundle.cell to bundle.trustDomain }
            .toSet()
        val isUntrusted =
            bundles.isSynced && peerings.any { peering -> peering.cell to peering.trustDomain !in trusted }
        val isLeading = ticked.load()?.let { mark -> mark.elapsedNow() < LEADING_SPAN } == true
        val isFailing = isLeading && peerings.any { peering -> statuses[peering.cell]?.isFailing == true }
        return Health.degraded(ReasonCode.Reported).takeIf { isUntrusted || isFailing } ?: Health.Up
    }

    fun begin() {
        running.clear()
        statuses.clear()
    }

    suspend fun tick(fence: Fence) {
        coroutineScope { start(this, fence) }
    }

    fun start(scope: CoroutineScope, fence: Fence) {
        val peerings = peerings()
        val cells = peerings.map { peering -> peering.cell }.toSet()
        statuses.keys.retainAll(cells)
        val share = limits.shareOf(peerings.size)
        peerings.forEach { peering ->
            val status = statuses.computeIfAbsent(peering.cell) { PeerStatus() }
            started(scope, work = TRUST, cell = peering.cell) { trust.exchanged(peering, status, fence) }
            imports?.let { found ->
                started(scope, work = SLICES, cell = peering.cell) {
                    found.imported(peering = peering, status = status, share = share, fence = fence)
                }
            }
        }
        if (parts.peeringCache.isSynced) {
            started(scope, work = CLEANUP, cell = null) { forgotten(cells.takeIf { isFederated }.orEmpty(), fence) }
        }
        ticked.store(timeSource.markNow())
    }

    private fun peerings(): List<ControlPlanePeering> {
        val known = parts.peeringCache.snapshot.items.values
        val foreign = known.filter { peering -> peering.cell != parts.locality.cell }
        return foreign.sortedBy { peering -> peering.metadata.name }.distinctBy { peering -> peering.cell }
    }

    private fun started(scope: CoroutineScope, work: String, cell: String?, block: suspend () -> Unit) {
        val key = listOfNotNull(work, cell).joinToString(separator = "/")
        val isBusy = running[key]?.isActive == true
        if (!isBusy) running[key] = scope.launch { faults.contained(work = work, subject = cell, block = block) }
    }

    private suspend fun forgotten(cells: Set<String>, fence: Fence) {
        val slices = parts.cachedSlices()?.asFlow() ?: parts.endpointSlices.all()
        val isForgotten = { slice: ControlPlaneEndpointSlice ->
            slice.origin.cell != parts.locality.cell && slice.origin.cell !in cells
        }
        slices.filter { slice -> isForgotten(slice) }.collect { slice -> val _ = parts.removed(slice, fence) }
        val bundles = parts.trustBundles.list().getOrNull()
        val untrusted = bundles?.items.orEmpty().filter { bundle -> bundle.cell !in cells }
        untrusted.forEach { bundle ->
            val version = bundle.metadata.resourceVersion
            parts.trustBundles.delete(name = bundle.metadata.name, version = version, fence = fence)
        }
    }

    companion object {
        const val WORK: String = "federation"
        private const val TRUST: String = "federation.trust"
        private const val SLICES: String = "federation.slices"
        private const val CLEANUP: String = "federation.cleanup"
        private val LEADING_SPAN = 1.minutes
    }
}
