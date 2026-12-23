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

package com.davils.kortex.network.client

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.random.Entropy
import com.davils.kortex.network.client.internal.Balancer
import com.davils.kortex.network.client.internal.Place
import kotlin.time.TimeSource

/**
 * Picks the endpoint of the next call as the clients do, with the default [Locality] and IPC preferred, so that the
 * benchmarks of Kortex can measure it.
 *
 * Shared between the modules of Kortex; not meant for consumers. Thread-safe.
 *
 * @param balancing how the endpoint of one tier is chosen.
 * @param entropy the randomness of the power of two choices.
 * @param timeSource the time the ejections run on.
 * @since 1.0.0
 */
@DavilsInternal
public class EndpointPicker(balancing: Balancing, entropy: Entropy, timeSource: TimeSource.WithComparableMarks) {
    private val balancer: Balancer = Balancer(
        balancing = balancing,
        isIpcPreferred = true,
        entropy = entropy,
        timeSource = timeSource,
    )

    /**
     * Picks one of [endpoints] for a caller in [zone], [cell] and [region].
     *
     * @param endpoints the endpoints of the service.
     * @param zone the zone of the caller, or `null`.
     * @param cell the cell of the caller, or `null`.
     * @param region the region of the caller, or `null`.
     * @return the endpoint, or `null` when none may take the call.
     * @since 1.0.0
     */
    public fun pick(endpoints: List<Endpoint>, zone: String?, cell: String?, region: String?): Endpoint? {
        val place = Place(zone = zone, cell = cell, region = region)
        val chosen = balancer.choose(endpoints = endpoints, isMeshOnly = false, isMeshReachable = true, place = place)
        return chosen?.endpoint
    }
}
