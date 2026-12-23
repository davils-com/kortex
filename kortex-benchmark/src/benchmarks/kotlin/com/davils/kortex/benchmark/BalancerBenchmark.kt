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

@file:OptIn(DavilsInternal::class)

package com.davils.kortex.benchmark

import com.davils.konnect.core.port.Port
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.random.SecureEntropy
import com.davils.kortex.network.client.Balancing
import com.davils.kortex.network.client.Endpoint
import com.davils.kortex.network.client.EndpointPicker
import kotlinx.benchmark.Benchmark
import kotlinx.benchmark.Scope
import kotlinx.benchmark.State
import kotlin.time.TimeSource

@State(Scope.Benchmark)
class BalancerBenchmark {
    private val endpoints: List<Endpoint> = List(ENDPOINTS) { index ->
        Endpoint.Mesh(
            host = "10.0.${index / ZONES}.${index % ZONES + 1}",
            port = Port(PORT),
            zone = "zone-${index % ZONES}",
            cell = "cell-${index % CELLS}",
            region = REGION,
            weight = index % MAX_WEIGHT + 1,
        )
    }
    private val drawn: EndpointPicker = EndpointPicker(Balancing.PowerOfTwo, SecureEntropy, TimeSource.Monotonic)
    private val turned: EndpointPicker = EndpointPicker(Balancing.RoundRobin, SecureEntropy, TimeSource.Monotonic)

    @Benchmark
    fun powerOfTwo(): Endpoint? = drawn.pick(endpoints = endpoints, zone = ZONE, cell = CELL, region = REGION)

    @Benchmark
    fun roundRobin(): Endpoint? = turned.pick(endpoints = endpoints, zone = ZONE, cell = CELL, region = REGION)

    private companion object {
        private const val ENDPOINTS: Int = 30
        private const val ZONES: Int = 3
        private const val CELLS: Int = 2
        private const val MAX_WEIGHT: Int = 4
        private const val PORT: Int = 9443
        private const val ZONE: String = "zone-0"
        private const val CELL: String = "cell-0"
        private const val REGION: String = "eu"
    }
}
