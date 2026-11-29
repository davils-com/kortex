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

package com.davils.kortex.fixture.raft

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.raft.core.CoreSettings

public class Simulation(
    private val seed: Long,
    private val size: Int = 5,
    private val settings: CoreSettings = CoreSettings(),
) {
    public var steps: Int = 400
    public var keys: Int = 8
    public var dropPercent: Int = 5
    public var duplicatePercent: Int = 2
    public var crashPercent: Int = 2
    public var restartPercent: Int = 20
    public var partitionPercent: Int = 2
    public var compactPercent: Int = 3
    public var operationPercent: Int = 40

    public fun run(): Cluster {
        val random = SplitMix(seed)
        val cluster = Cluster(size = size, random = SplitMix(random.nextLong()), settings = settings)
        cluster.dropPercent = dropPercent
        cluster.duplicatePercent = duplicatePercent
        var written = 0
        repeat(steps) {
            cluster.tickAll()
            cluster.deliverDue()
            disturb(cluster, random)
            if (random.chance(operationPercent)) {
                val key = "k${random.nextInt(keys)}"
                val isWrite = random.chance(HALF)
                written += 1
                val via = cluster.ids[random.nextInt(size)]
                val isForwarded = random.chance(HALF)
                if (isWrite && isForwarded) cluster.put(key = key, value = "v$written", via = via)
                if (isWrite && !isForwarded) cluster.put(key = key, value = "v$written")
                if (!isWrite) cluster.get(key)
            }
        }
        settle(cluster)
        return cluster
    }

    private fun disturb(cluster: Cluster, random: SplitMix) {
        val up = cluster.ids.filter { id -> cluster.node(id).isUp }
        val down = cluster.ids - up.toSet()
        val isCrashable = down.size < (size - 1) / 2
        if (isCrashable && random.chance(crashPercent)) cluster.crash(up[random.nextInt(up.size)])
        if (down.isNotEmpty() && random.chance(restartPercent)) cluster.restart(down[random.nextInt(down.size)])
        if (random.chance(partitionPercent)) split(cluster, random)
        if (random.chance(partitionPercent * PARTITION_HEALING)) cluster.heal()
        if (random.chance(compactPercent)) cluster.compact(up[random.nextInt(up.size)])
    }

    private fun split(cluster: Cluster, random: SplitMix) {
        val shuffled = random.shuffled(cluster.ids)
        val cut = 1 + random.nextInt(size - 1)
        cluster.partition(shuffled.take(cut).toSet(), shuffled.drop(cut).toSet())
    }

    private fun settle(cluster: Cluster) {
        cluster.heal()
        cluster.dropPercent = 0
        cluster.duplicatePercent = 0
        cluster.ids.filterNot { id -> cluster.node(id).isUp }.forEach(cluster::restart)
        cluster.run(SETTLE_TICKS)
    }

    private companion object {
        private const val HALF: Int = 50
        private const val PARTITION_HEALING: Int = 4
        private const val SETTLE_TICKS: Int = 100
    }
}
