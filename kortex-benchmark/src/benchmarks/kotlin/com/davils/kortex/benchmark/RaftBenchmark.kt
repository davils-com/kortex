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
import com.davils.kortex.fixture.raft.Cluster
import kotlinx.benchmark.Benchmark
import kotlinx.benchmark.Param
import kotlinx.benchmark.Scope
import kotlinx.benchmark.Setup
import kotlinx.benchmark.State
import org.openjdk.jmh.annotations.Level

@State(Scope.Benchmark)
class RaftBenchmark {
    @Param("3", "5")
    var members: Int = 0

    private var cluster: Cluster = Cluster(size = 1)
    private var written: Long = 0L

    @Setup(Level.Iteration)
    fun prepare() {
        cluster = Cluster(size = members)
        cluster.awaitLeader()
        written = 0L
    }

    @Benchmark
    fun commit(): Long {
        written += 1
        val operation = checkNotNull(cluster.put(key = "key-${written % KEYS}", value = "value-$written")) {
            "The cluster took no write"
        }
        while (operation.completed == null) cluster.run(1)
        return written
    }

    private companion object {
        private const val KEYS: Long = 16L
    }
}
