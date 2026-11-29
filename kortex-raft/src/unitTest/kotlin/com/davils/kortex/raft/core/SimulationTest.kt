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

package com.davils.kortex.raft.core

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.fixture.raft.Cluster
import com.davils.kortex.fixture.raft.Linearizability
import com.davils.kortex.fixture.raft.Operation
import com.davils.kortex.fixture.raft.Simulation
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.ints.shouldBeGreaterThan

private const val SEEDS: Int = 200
private const val HARSH_SEEDS: Int = 100
private const val SMALL: Int = 3
private const val HARSH_DROPS: Int = 15
private const val HARSH_CRASHES: Int = 5
private const val HARSH_PARTITIONS: Int = 6

private fun operationOf(isWrite: Boolean, value: String?, invoked: Long, completed: Long): Operation {
    val operation = Operation(key = "k", isWrite = isWrite, invoked = invoked)
    operation.value = value
    operation.completed = completed
    return operation
}

private fun Cluster.shouldBeSafe(seed: Int) {
    withClue("seed $seed") {
        violations.shouldBeEmpty()
        Linearizability.check(history).shouldBeEmpty()
        history.count { operation -> operation.completed != null } shouldBeGreaterThan 0
    }
}

class SimulationTest : FunSpec({
    context("a group of five under drops, duplicates, partitions, crashes and compaction") {
        test("never breaks safety, stays linearizable and makes progress") {
            for (seed in 1..SEEDS) {
                val cluster = Simulation(seed = seed.toLong()).run()
                cluster.shouldBeSafe(seed)
            }
        }
    }

    context("a group of three under heavy faults") {
        test("never breaks safety and stays linearizable") {
            for (seed in 1..HARSH_SEEDS) {
                val simulation = Simulation(seed = seed.toLong(), size = SMALL)
                simulation.dropPercent = HARSH_DROPS
                simulation.crashPercent = HARSH_CRASHES
                simulation.partitionPercent = HARSH_PARTITIONS
                val cluster = simulation.run()
                cluster.shouldBeSafe(seed)
            }
        }
    }

    context("a group with the tightest flow control") {
        test("never breaks safety and stays linearizable") {
            val tight = CoreSettings(maxInflight = 1, maxAppendEntries = 1, maxAppendBytes = 1L)
            for (seed in 1..HARSH_SEEDS) {
                val cluster = Simulation(seed = seed.toLong(), settings = tight).run()
                cluster.shouldBeSafe(seed)
            }
        }
    }

    context("the check of linearizability") {
        test("finds a read that misses a write completed before it and a write that took effect twice") {
            val stale = listOf(
                operationOf(isWrite = true, value = "a", invoked = 0L, completed = 1L),
                operationOf(isWrite = false, value = null, invoked = 2L, completed = 3L),
            )
            Linearizability.check(stale) shouldHaveSize 1
            val reordered = listOf(
                operationOf(isWrite = true, value = "a", invoked = 0L, completed = 1L),
                operationOf(isWrite = true, value = "b", invoked = 2L, completed = 3L),
                operationOf(isWrite = false, value = "a", invoked = 4L, completed = 5L),
            )
            Linearizability.check(reordered) shouldHaveSize 1
            val overlapping = listOf(
                operationOf(isWrite = true, value = "a", invoked = 0L, completed = 4L),
                operationOf(isWrite = false, value = null, invoked = 1L, completed = 2L),
                operationOf(isWrite = false, value = "a", invoked = 3L, completed = 5L),
            )
            Linearizability.check(overlapping).shouldBeEmpty()
        }
    }
})
