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

package com.davils.kortex.controlplane.internal.rollout

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.controlplane.internal.cache.Cache
import com.davils.kortex.core.flags.bucketOf
import com.davils.kortex.network.api.controlplane.model.ControlPlaneInstance
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi

private const val FULL: Long = 10_000L

internal class Sampling(private val instances: Cache<ControlPlaneInstance>, private val most: Int = MOST) {
    private val counted: AtomicReference<Pair<Long, Map<String, Int>>> = AtomicReference(-1L to emptyMap())

    fun isSampled(instance: ControlPlaneInstance, seed: String): Boolean {
        val cohort = countsNow()[cohortOf(instance)] ?: 1
        val threshold = (FULL * most / cohort.coerceAtLeast(1)).coerceAtMost(FULL)
        return bucketOf(salt = seed, key = instance.metadata.name) < threshold
    }

    private fun countsNow(): Map<String, Int> {
        val snapshot = instances.snapshot
        val held = counted.load()
        if (held.first == snapshot.revision) return held.second
        val counts = snapshot.items.values
            .groupingBy(::cohortOf)
            .eachCount()
        counted.store(snapshot.revision to counts)
        return counts
    }

    private fun cohortOf(instance: ControlPlaneInstance): String = "${instance.spec.service}|${instance.spec.version}"

    private companion object {
        private const val MOST: Int = 32
    }
}
