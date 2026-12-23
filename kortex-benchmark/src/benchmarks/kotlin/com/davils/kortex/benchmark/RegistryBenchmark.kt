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

package com.davils.kortex.benchmark

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.controlplane.ControlPlane
import com.davils.kortex.controlplane.ControlPlaneFailure
import com.davils.kortex.controlplane.Registry
import com.davils.kortex.controlplane.etcd.Etcd
import com.davils.kortex.fixture.etcd.MemoryEtcd
import com.davils.kortex.fixture.etcd.memory
import com.davils.kortex.fixture.etcd.memoryEtcd
import com.davils.kortex.fixture.server.UnboundServer
import com.davils.kortex.network.api.controlplane.model.ControlPlaneAccessPolicy
import com.davils.kortex.network.api.controlplane.model.ControlPlaneEndpointSlice
import com.davils.kortex.network.api.controlplane.model.ControlPlaneInstance
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMetadata
import kotlinx.benchmark.Benchmark
import kotlinx.benchmark.Scope
import kotlinx.benchmark.Setup
import kotlinx.benchmark.State
import kotlinx.benchmark.TearDown

@State(Scope.Benchmark)
class RegistryBenchmark {
    private var harness: Harness? = null
    private var etcd: MemoryEtcd? = null
    private var registry: Registry? = null
    private var policy: ControlPlaneAccessPolicy = ControlPlaneAccessPolicy(
        metadata = ControlPlaneMetadata(name = POLICY),
        target = TARGET,
        sources = listOf(SOURCE),
    )

    @Setup
    fun prepare() {
        val opened = Harness()
        harness = opened
        val memory = opened.joined { memoryEtcd() }
        etcd = memory
        val running = opened.start(name = "registry-benchmark") {
            install(UnboundServer)
            install(Etcd) { memory(memory) }
            install(ControlPlane) { trustDomain = TRUST_DOMAIN }
        }
        registry = checkNotNull(running.addon(ControlPlane)) { "The control plane did not start" }
        checkNotNull(write()) { "The registry refused a write" }
    }

    @TearDown
    fun release() {
        harness?.close()
        etcd?.close()
    }

    @Benchmark
    fun write(): ControlPlaneAccessPolicy? = on { opened ->
        val written = opened.put(policy).getOrNull()
        written?.let { kept -> policy = kept }
        written
    }

    @Benchmark
    fun read(): Outcome<List<ControlPlaneEndpointSlice>, ControlPlaneFailure> = on { opened ->
        opened.endpoints(
            TARGET,
        )
    }

    @Benchmark
    fun list(): List<ControlPlaneInstance>? = on { opened -> opened.instances().getOrNull() }

    private fun <T> on(block: suspend (Registry) -> T): T {
        val opened = checkNotNull(registry) { "No registry is open" }
        val running = checkNotNull(harness) { "No service runs" }
        return running.joined { block(opened) }
    }

    private companion object {
        private const val TRUST_DOMAIN: String = "kortex.test"
        private const val POLICY: String = "orders-to-payments"
        private const val TARGET: String = "payments"
        private const val SOURCE: String = "orders"
    }
}
