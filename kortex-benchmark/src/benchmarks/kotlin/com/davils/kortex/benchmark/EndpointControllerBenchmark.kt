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

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.controlplane.plannedSlicesOf
import com.davils.kortex.network.api.controlplane.model.ControlPlaneEndpoint
import com.davils.kortex.network.api.controlplane.model.ControlPlaneEndpointSlice
import com.davils.kortex.network.api.controlplane.model.ControlPlaneInstance
import com.davils.kortex.network.api.controlplane.model.ControlPlaneInstanceSpec
import com.davils.kortex.network.api.controlplane.model.ControlPlaneInstanceStatus
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMetadata
import kotlinx.benchmark.Benchmark
import kotlinx.benchmark.BenchmarkMode
import kotlinx.benchmark.BenchmarkTimeUnit
import kotlinx.benchmark.Mode
import kotlinx.benchmark.OutputTimeUnit
import kotlinx.benchmark.Scope
import kotlinx.benchmark.Setup
import kotlinx.benchmark.State
import kotlin.time.Instant

@State(Scope.Benchmark)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(BenchmarkTimeUnit.MILLISECONDS)
class EndpointControllerBenchmark {
    private val now: Instant = Instant.fromEpochSeconds(START)
    private var ready: List<ControlPlaneInstance> = emptyList()
    private var oneDown: List<ControlPlaneInstance> = emptyList()
    private var slices: List<ControlPlaneEndpointSlice> = emptyList()
    private var turn: Int = 0

    @Setup
    fun prepare() {
        ready = List(INSTANCES) { index -> instanceOf(index = index, isReady = true) }
        oneDown = listOf(instanceOf(index = 0, isReady = false)) + ready.drop(1)
        val perService = List(SERVICES) { service ->
            planned(service = serviceOf(service), instances = ready, held = emptyList())
        }
        slices = perService.flatten()
    }

    @Benchmark
    fun planDirtyService(): Int {
        turn += 1
        val instances = oneDown.takeIf { turn % 2 == 0 } ?: ready
        return planned(service = serviceOf(0), instances = instances, held = slices).size
    }

    private fun planned(
        service: String,
        instances: List<ControlPlaneInstance>,
        held: List<ControlPlaneEndpointSlice>,
    ): List<ControlPlaneEndpointSlice> = plannedSlicesOf(
        cell = CELL,
        region = CELL,
        service = service,
        instances = instances,
        slices = held,
        now = now,
    )

    private fun serviceOf(index: Int): String = "service-$index"

    private fun instanceOf(index: Int, isReady: Boolean): ControlPlaneInstance {
        val name = "instance-$index"
        return ControlPlaneInstance(
            metadata = ControlPlaneMetadata(name = name),
            spec = ControlPlaneInstanceSpec(
                service = serviceOf(index % SERVICES),
                version = VERSION,
                endpoint = ControlPlaneEndpoint(instance = name),
            ),
            status = ControlPlaneInstanceStatus(ready = isReady),
        )
    }

    private companion object {
        private const val INSTANCES: Int = 10_000
        private const val SERVICES: Int = 100
        private const val START: Long = 1_800_000_000L
        private const val CELL: String = "default"
        private const val VERSION: String = "1.0.0"
    }
}
