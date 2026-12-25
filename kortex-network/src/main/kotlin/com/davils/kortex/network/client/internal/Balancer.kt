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

package com.davils.kortex.network.client.internal

import com.davils.kore.core.random.Entropy
import com.davils.kortex.network.client.Balancing
import com.davils.kortex.network.client.Endpoint
import com.davils.kortex.network.client.Locality
import com.davils.kortex.network.client.LocalityMode
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.atomics.AtomicLong
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.fetchAndIncrement
import kotlin.time.TimeSource

@OptIn(ExperimentalAtomicApi::class)
internal class Balancer(
    private val balancing: Balancing,
    private val isIpcPreferred: Boolean,
    private val entropy: Entropy,
    private val timeSource: TimeSource.WithComparableMarks,
    private val locality: Locality = Locality.DEFAULT,
    private val picks: Picks? = null,
) {
    private val states: ConcurrentHashMap<Endpoint, EndpointState> = ConcurrentHashMap()
    private val meshRoutes: AtomicReference<Route?> = AtomicReference(null)
    private val anyRoutes: AtomicReference<Route?> = AtomicReference(null)
    private val turn: AtomicLong = AtomicLong(0L)
    private val spread: AtomicLong = AtomicLong(0L)
    private val isRouted: Boolean = locality.mode == LocalityMode.Prefer

    fun choose(
        endpoints: List<Endpoint>,
        isMeshOnly: Boolean,
        isMeshReachable: Boolean,
        place: Place = Place(zone = null, cell = null, region = null),
        tried: Set<Endpoint> = emptySet(),
    ): EndpointState? {
        val route = routeOf(
            endpoints = endpoints,
            isMeshOnly = isMeshOnly,
            isMeshReachable = isMeshReachable,
            place = place,
        )
        return choose(route, tried)
    }

    fun choose(route: Route, tried: Set<Endpoint>): EndpointState? {
        val isPanicking = isPanicking(route)
        val untried = route.without(tried)
        return chosenOf(untried, isPanicking)
            ?: broadly(candidates = untried.reserve, isPanicking = false)
            ?: chosenOf(route, isPanicking)
            ?: broadly(candidates = route.reserve, isPanicking = false)
    }

    fun routeOf(endpoints: List<Endpoint>, isMeshOnly: Boolean, isMeshReachable: Boolean, place: Place): Route {
        val held = meshRoutes.takeIf { isMeshOnly } ?: anyRoutes
        val current = held.load()?.takeIf { route -> route.isFor(endpoints, place, isMeshReachable) }
        return current ?: built(
            endpoints = endpoints,
            isMeshOnly = isMeshOnly,
            isMeshReachable = isMeshReachable,
            place = place,
        ).also { route -> held.store(route) }
    }

    private fun isPanicking(route: Route): Boolean {
        val allowed = route.candidates + route.reserve
        val healthy = allowed.count { state -> !state.isEjected }
        return healthy < allowed.size * locality.panicThreshold
    }

    private fun chosenOf(route: Route, isPanicking: Boolean): EndpointState? {
        val broad = route.candidates.takeIf { !isPanicking } ?: panickingOf(route)
        if (isPanicking || !isRouted) return broadly(candidates = broad, isPanicking = isPanicking)
        val tier = tierOf(route.tiers)
        return tier?.let { found -> zoned(group = route.tiers[found], tier = found) }
    }

    private fun panickingOf(route: Route): List<EndpointState> {
        val isPreferredHealthy = route.candidates.any { state -> !state.isEjected }
        val all = route.candidates + route.reserve
        return route.candidates.takeIf { isPreferredHealthy } ?: all
    }

    private fun zoned(group: List<EndpointState>, tier: Int): EndpointState? {
        val chosen = pick(group, isHealthyOnly = true)
        if (chosen != null) picks?.zoned(tier)
        return chosen
    }

    private fun broadly(candidates: List<EndpointState>, isPanicking: Boolean): EndpointState? {
        val chosen = pick(candidates, isHealthyOnly = !isPanicking) ?: return null
        if (isPanicking) picks?.panicked()
        if (!isPanicking) picks?.unrouted()
        return chosen
    }

    private fun built(endpoints: List<Endpoint>, isMeshOnly: Boolean, isMeshReachable: Boolean, place: Place): Route {
        forgetUnused(endpoints.toSet())
        val reachable = endpoints.filter { endpoint -> isEligible(endpoint, isMeshOnly, isMeshReachable) }
        val allowed = reachable.filter { endpoint -> isAllowed(endpoint, place) }
        val current = allowed.filterNot(Endpoint::isStale).ifEmpty { allowed }
        val onHost = current.filterIsInstance<Endpoint.Ipc>()
        val local = onHost.takeIf { isIpcPreferred }.orEmpty()
        val preferred = local.ifEmpty { current }
        val [chosen, others] = allowed.partition { endpoint -> endpoint in preferred }
        val candidates = statesOf(chosen)
        return Route(
            endpoints = endpoints,
            place = place,
            isMeshReachable = isMeshReachable,
            candidates = candidates,
            tiers = tiersOf(candidates, place),
            reserve = statesOf(others),
        )
    }

    private fun forgetUnused(offered: Set<Endpoint>) {
        states.values.removeIf { state -> state.isUnused && state.endpoint !in offered }
    }

    private fun isAllowed(endpoint: Endpoint, place: Place): Boolean =
        !isRouted || locality.isCrossRegion || tierOf(endpoint, place) < FAR_TIER

    private fun tiersOf(candidates: List<EndpointState>, place: Place): List<List<EndpointState>> {
        val tiers = candidates.associateWith { state -> tierOf(state.endpoint, place) }
        val zoned = tiers.values.count { tier -> tier == ZONE_TIER }
        val isZoneSmall = zoned < locality.minZoneEndpoints
        val merged = candidates.groupBy { state ->
            val tier = tiers.getValue(state)
            CELL_TIER.takeIf { tier == ZONE_TIER && isZoneSmall } ?: tier
        }
        return (ZONE_TIER..FAR_TIER).map { tier -> merged[tier].orEmpty() }
    }

    private fun tierOf(tiers: List<List<EndpointState>>): Int? {
        val shares = DoubleArray(tiers.size) { index ->
            val group = tiers[index]
            val healthy = group.count { state -> !state.isEjected }
            shareOf(healthy = healthy, total = group.size, overprovisioning = locality.overprovisioning)
        }
        val drawn = spread.fetchAndIncrement() * GOLDEN_RATIO % 1.0
        return tierAt(loadsOf(shares), drawn)
    }

    private fun isEligible(endpoint: Endpoint, isMeshOnly: Boolean, isMeshReachable: Boolean): Boolean =
        when (endpoint) {
            is Endpoint.Mesh -> isMeshReachable
            is Endpoint.Ipc -> !isMeshOnly
        }

    private fun statesOf(endpoints: List<Endpoint>): List<EndpointState> = endpoints.map { endpoint ->
        val state = states.computeIfAbsent(endpoint) { added -> EndpointState(added, timeSource) }
        state.offered(endpoint)
        state
    }

    private fun pick(group: List<EndpointState>, isHealthyOnly: Boolean): EndpointState? {
        val weights = IntArray(group.size) { index -> weightIn(group[index], isHealthyOnly) }
        val total = weights.sum()
        if (total == 0) return null
        return when (balancing) {
            Balancing.RoundRobin -> group[weightedAt(weights, (turn.fetchAndIncrement() % total).toInt())]
            Balancing.PowerOfTwo -> lessLoaded(group, weights, total)
        }
    }

    private fun weightIn(state: EndpointState, isHealthyOnly: Boolean): Int {
        val isTaking = !isHealthyOnly || !state.isEjected
        return weightOf(state.endpoint).takeIf { isTaking } ?: 0
    }

    private fun weightedAt(weights: IntArray, point: Int): Int {
        var remaining = point
        return weights.indices.first { index ->
            val isHit = remaining < weights[index]
            remaining -= weights[index]
            isHit
        }
    }

    private fun lessLoaded(group: List<EndpointState>, weights: IntArray, total: Int): EndpointState {
        val bits = entropy.nextLong()
        val first = weightedAt(weights, ((bits ushr HALF_BITS) % total).toInt())
        val second = weightedAt(weights, ((bits and LOW_BITS) % total).toInt())
        val isFirstLighter = group[first].inFlight * weights[second] <= group[second].inFlight * weights[first]
        return group[first.takeIf { isFirstLighter } ?: second]
    }

    private companion object {
        private const val GOLDEN_RATIO: Double = 0.618_033_988_749_895
        private const val HALF_BITS: Int = 32
        private const val LOW_BITS: Long = 0xFFFF_FFFFL
    }
}
