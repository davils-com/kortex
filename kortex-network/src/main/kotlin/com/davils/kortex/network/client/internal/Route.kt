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

import com.davils.kortex.network.client.Endpoint

internal class Route(
    val endpoints: List<Endpoint>,
    val place: Place,
    val isMeshReachable: Boolean,
    val candidates: List<EndpointState>,
    val tiers: List<List<EndpointState>>,
    val reserve: List<EndpointState> = emptyList(),
) {
    fun isFor(offered: List<Endpoint>, where: Place, isReachable: Boolean): Boolean =
        isOffered(offered) && where == place && isReachable == isMeshReachable

    private fun isOffered(offered: List<Endpoint>): Boolean {
        if (offered === endpoints) return true
        val pairs = offered.zip(endpoints)
        return offered == endpoints && pairs.all { (theirs, held) -> isSteeredAlike(one = theirs, other = held) }
    }

    fun hasHealthyBesides(tried: Set<Endpoint>): Boolean {
        val untried = without(tried)
        return (untried.candidates + untried.reserve).any { state -> !state.isEjected }
    }

    fun without(tried: Set<Endpoint>): Route {
        if (tried.isEmpty()) return this
        return Route(
            endpoints = endpoints,
            place = place,
            isMeshReachable = isMeshReachable,
            candidates = untried(candidates, tried),
            tiers = tiers.map { tier -> untried(tier, tried) },
            reserve = untried(reserve, tried),
        )
    }

    private fun untried(states: List<EndpointState>, tried: Set<Endpoint>): List<EndpointState> =
        states.filter { state -> state.endpoint !in tried }
}
