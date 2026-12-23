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
@file:OptIn(DavilsInternal::class, ExperimentalAtomicApi::class)

package com.davils.kortex.benchmark

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.controlplane.ControlPlane
import com.davils.kortex.controlplane.PolicyCache
import com.davils.kortex.controlplane.Registry
import com.davils.kortex.controlplane.etcd.Etcd
import com.davils.kortex.fixture.etcd.MemoryEtcd
import com.davils.kortex.fixture.etcd.memory
import com.davils.kortex.fixture.etcd.memoryEtcd
import com.davils.kortex.fixture.server.UnboundServer
import com.davils.kortex.network.api.controlplane.model.ControlPlaneAccessPolicy
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMetadata
import kotlinx.benchmark.Benchmark
import kotlinx.benchmark.BenchmarkMode
import kotlinx.benchmark.BenchmarkTimeUnit
import kotlinx.benchmark.Mode
import kotlinx.benchmark.OutputTimeUnit
import kotlinx.benchmark.Scope
import kotlinx.benchmark.Setup
import kotlinx.benchmark.State
import kotlinx.benchmark.TearDown
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.incrementAndFetch
import kotlin.time.Duration.Companion.milliseconds

@State(Scope.Benchmark)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(BenchmarkTimeUnit.MILLISECONDS)
class WatchCacheBenchmark {
    private var harness: Harness? = null
    private var etcd: MemoryEtcd? = null
    private var registry: Registry? = null
    private val received: AtomicInt = AtomicInt(0)
    private val pending: AtomicReference<CompletableDeferred<Unit>> = AtomicReference(CompletableDeferred())
    private val jobs: MutableList<Job> = mutableListOf()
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
        val running = opened.start(name = "watch-cache-benchmark") {
            install(UnboundServer)
            install(Etcd) { memory(memory) }
            install(ControlPlane) { trustDomain = TRUST_DOMAIN }
        }
        registry = checkNotNull(running.addon(ControlPlane)) { "The control plane did not start" }
        val client = checkNotNull(running.addon(Etcd)) { "etcd did not start" }
        val cache = PolicyCache(client)
        jobs += opened.launched { cache.run() }
        opened.joined {
            while (!cache.isSynced) delay(POLL)
        }
        repeat(SUBSCRIBERS) { jobs += opened.launched { cache.revisions().collect { _ -> counted() } } }
        opened.joined {
            while (cache.watchers < SUBSCRIBERS) delay(POLL)
        }
        fanOut()
    }

    @TearDown
    fun release() {
        jobs.forEach(Job::cancel)
        harness?.close()
        etcd?.close()
    }

    @Benchmark
    fun fanOut(): Int {
        val opened = checkNotNull(registry) { "No registry is open" }
        val running = checkNotNull(harness) { "No service runs" }
        return running.joined {
            val awaited = CompletableDeferred<Unit>()
            received.store(0)
            pending.store(awaited)
            val written = opened.put(policy).getOrNull()
            written?.let { kept -> policy = kept }
            awaited.await()
            received.load()
        }
    }

    private fun counted() {
        if (received.incrementAndFetch() == SUBSCRIBERS) pending.load().complete(Unit)
    }

    private companion object {
        private const val SUBSCRIBERS: Int = 10_000
        private const val TRUST_DOMAIN: String = "kortex.test"
        private const val POLICY: String = "orders-to-payments"
        private const val TARGET: String = "payments"
        private const val SOURCE: String = "orders"

        private val POLL = 10.milliseconds
    }
}
