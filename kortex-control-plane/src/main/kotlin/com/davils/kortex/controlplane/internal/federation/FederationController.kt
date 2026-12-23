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
import com.davils.kore.core.failure.attempted
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.controlplane.ControlPlaneEvent
import com.davils.kortex.controlplane.internal.api.Parts
import com.davils.kortex.controlplane.internal.registry.Fence
import com.davils.kortex.network.api.controlplane.model.ControlPlaneEndpointSlice
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMetadata
import com.davils.kortex.network.api.controlplane.model.ControlPlanePeering
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

internal class FederationController(
    private val parts: Parts,
    private val peers: Peers,
    private val check: BundleCheck,
    private val clock: Clock,
    private val maxImported: Int = MAX_IMPORTED_ENDPOINTS,
) {
    private val heard: MutableMap<String, Instant> = mutableMapOf()
    private val connected: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val ticked: AtomicReference<Instant?> = AtomicReference(null)

    fun health(): Health {
        val last = ticked.load() ?: return Health.Up
        val isLeading = clock.now() - last < LEADING_SPAN
        val peered = parts.peeringCache.snapshot.items.values
            .map { peering -> peering.cell }
        val isSilent = isLeading && !connected.containsAll(peered)
        return Health.degraded(ReasonCode.Reported).takeIf { isSilent } ?: Health.Up
    }

    suspend fun tick(fence: Fence) {
        val snapshot = parts.peeringCache.snapshot
        val peerings = snapshot.items.values
        val cells = peerings.map { peering -> peering.cell }.toSet()
        heard.keys.retainAll(cells)
        connected.retainAll(cells)
        var budget = maxImported
        peerings.forEach { peering ->
            attempted { exchanged(peering, fence) }
            val taken = attempted { imported(peering = peering, fence = fence, budget = budget) }.getOrNull() ?: 0
            budget = (budget - taken).coerceAtLeast(0)
        }
        if (snapshot.isSynced) attempted { forgotten(cells, fence) }
        ticked.store(clock.now())
    }

    private suspend fun forgotten(cells: Set<String>, fence: Fence) {
        val own = parts.locality.cell
        val slices = parts.endpointSlices.list()
        val held = slices.getOrNull()?.items.orEmpty()
        held.filter { slice -> slice.origin.cell != own && slice.origin.cell !in cells }.forEach { slice ->
            dropped(slice, fence)
        }
        val bundles = parts.trustBundles.list()
        val trusted = bundles.getOrNull()?.items.orEmpty()
        trusted.filter { bundle -> bundle.cell !in cells }.forEach { bundle ->
            val version = bundle.metadata.resourceVersion
            parts.trustBundles.delete(name = bundle.metadata.name, version = version, fence = fence)
        }
    }

    private suspend fun exchanged(peering: ControlPlanePeering, fence: Fence) {
        val offered = peers.bundleOf(peering) ?: return
        val held = parts.trustBundles.get(peering.cell)
        val stored = held.getOrNull()?.resource
        val version = stored?.run { metadata.resourceVersion }
        val metadata = ControlPlaneMetadata(name = peering.cell, resourceVersion = version)
        val bundle = offered.copy(metadata = metadata, cell = peering.cell, region = peering.region)
        if (check.isAccepted(bundle = bundle, stored = stored)) parts.trustBundles.put(resource = bundle, fence = fence)
    }

    private suspend fun imported(peering: ControlPlanePeering, fence: Fence, budget: Int): Int {
        val listing = parts.endpointSlices.list()
        val local = listing.getOrNull()?.items ?: return 0
        val held = local.filter { slice -> slice.origin.cell == peering.cell }
        val now = clock.now()
        val offered = peers.slicesOf(peering)?.filter { slice -> isImported(peering, slice) }
        val accepted = offered?.let { found -> withinBudget(found, budget) }
        return accepted?.let { kept -> connectedTo(peering = peering, held = held, kept = kept, fence = fence) }
            ?: lost(peering = peering, held = held, now = now, fence = fence)
    }

    private fun withinBudget(offered: List<ControlPlaneEndpointSlice>, budget: Int): List<ControlPlaneEndpointSlice> {
        var left = budget
        return offered.takeWhile { slice ->
            left -= slice.endpoints.size
            left >= 0
        }
    }

    private suspend fun connectedTo(
        peering: ControlPlanePeering,
        held: List<ControlPlaneEndpointSlice>,
        kept: List<ControlPlaneEndpointSlice>,
        fence: Fence,
    ): Int {
        replaced(held = held, wanted = kept, fence = fence)
        heard[peering.cell] = clock.now()
        if (connected.add(peering.cell)) parts.report(ControlPlaneEvent.PeerConnected(peering.cell))
        return kept.sumOf { slice -> slice.endpoints.size }
    }

    private suspend fun lost(
        peering: ControlPlanePeering,
        held: List<ControlPlaneEndpointSlice>,
        now: Instant,
        fence: Fence,
    ): Int {
        if (connected.remove(peering.cell)) parts.report(ControlPlaneEvent.PeerLost(peering.cell))
        aged(peering = peering, held = held, now = now, fence = fence)
        return held.sumOf { slice -> slice.endpoints.size }
    }

    private fun isImported(peering: ControlPlanePeering, slice: ControlPlaneEndpointSlice): Boolean {
        val isSized = slice.endpoints.size <= MAX_SLICE_ENDPOINTS
        return isSized && slice.service in peering.imports && slice.origin.cell == peering.cell
    }

    private suspend fun replaced(
        held: List<ControlPlaneEndpointSlice>,
        wanted: List<ControlPlaneEndpointSlice>,
        fence: Fence,
    ) {
        val kept = held.associateBy { slice -> slice.metadata.name }
        wanted.forEach { slice ->
            val version = kept[slice.metadata.name]?.run { metadata.resourceVersion }
            val local = slice.copy(
                metadata = ControlPlaneMetadata(name = slice.metadata.name, resourceVersion = version),
            )
            parts.endpointSlices.put(resource = local, fence = fence)
        }
        val names = wanted.map { slice -> slice.metadata.name }.toSet()
        held.filterNot { slice -> slice.metadata.name in names }.forEach { slice -> dropped(slice, fence) }
    }

    private suspend fun aged(
        peering: ControlPlanePeering,
        held: List<ControlPlaneEndpointSlice>,
        now: Instant,
        fence: Fence,
    ) {
        val since = heard.getOrPut(peering.cell) { now }
        val ttl = (peering.importTtlSeconds ?: DEFAULT_TTL_SECONDS).seconds
        val silence = now - since
        if (silence >= ttl) return held.forEach { slice -> dropped(slice, fence) }
        if (silence < ttl / 2) return
        held.filter { slice -> slice.endpoints.any { endpoint -> !endpoint.conditions.stale } }.forEach { slice ->
            val stale = slice.endpoints.map { endpoint ->
                endpoint.copy(
                    conditions = endpoint.conditions.copy(stale = true, staleSince = since.toEpochMilliseconds()),
                )
            }
            parts.endpointSlices.put(resource = slice.copy(endpoints = stale), fence = fence)
        }
    }

    private suspend fun dropped(slice: ControlPlaneEndpointSlice, fence: Fence) {
        parts.endpointSlices.delete(name = slice.metadata.name, version = slice.metadata.resourceVersion, fence = fence)
    }

    private companion object {
        private const val DEFAULT_TTL_SECONDS: Int = 300
        private const val MAX_SLICE_ENDPOINTS: Int = 1024
        private const val MAX_IMPORTED_ENDPOINTS: Int = 100_000
        private val LEADING_SPAN = 1.minutes
    }
}
