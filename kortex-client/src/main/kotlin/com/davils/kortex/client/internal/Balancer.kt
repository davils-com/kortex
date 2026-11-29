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

package com.davils.kortex.client.internal

import com.davils.kore.core.random.Entropy
import com.davils.kortex.client.Balancing
import com.davils.kortex.client.Endpoint
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.atomics.AtomicLong
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.fetchAndIncrement
import kotlin.time.TimeSource

@OptIn(ExperimentalAtomicApi::class)
internal class Balancer(
    private val balancing: Balancing,
    private val isIpcPreferred: Boolean,
    private val entropy: Entropy,
    private val timeSource: TimeSource.WithComparableMarks,
) {
    private val states: ConcurrentHashMap<Endpoint, EndpointState> = ConcurrentHashMap()
    private val turn: AtomicLong = AtomicLong(0L)

    fun choose(endpoints: List<Endpoint>, isMeshOnly: Boolean, isMeshReachable: Boolean): EndpointState? {
        states.keys.retainAll(endpoints.toSet())
        val reachable = endpoints.filter { endpoint -> isEligible(endpoint, isMeshOnly, isMeshReachable) }
        val onHost = reachable.filterIsInstance<Endpoint.Ipc>()
        val local = onHost.takeIf { isIpcPreferred }.orEmpty()
        val preferred = local.ifEmpty { reachable }
        val candidates = statesOf(preferred)
        val healthy = candidates.filterNot { state -> state.isEjected }
        return pick(healthy.ifEmpty { candidates })
    }

    private fun isEligible(endpoint: Endpoint, isMeshOnly: Boolean, isMeshReachable: Boolean): Boolean =
        when (endpoint) {
            is Endpoint.Mesh -> isMeshReachable
            is Endpoint.Ipc -> !isMeshOnly
        }

    private fun statesOf(endpoints: List<Endpoint>): List<EndpointState> = endpoints.map { endpoint ->
        states.computeIfAbsent(endpoint) { added -> EndpointState(added, timeSource) }
    }

    private fun pick(candidates: List<EndpointState>): EndpointState? {
        if (candidates.size < 2) return candidates.firstOrNull()
        return when (balancing) {
            Balancing.RoundRobin -> candidates[(turn.fetchAndIncrement() % candidates.size).toInt()]
            Balancing.PowerOfTwo -> lessLoaded(candidates)
        }
    }

    private fun lessLoaded(candidates: List<EndpointState>): EndpointState {
        val first = candidates[entropy.nextInt(candidates.size)]
        val second = candidates[entropy.nextInt(candidates.size)]
        return first.takeIf { first.inFlight <= second.inFlight } ?: second
    }
}
