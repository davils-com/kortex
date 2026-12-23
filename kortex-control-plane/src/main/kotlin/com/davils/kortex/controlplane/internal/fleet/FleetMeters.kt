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

package com.davils.kortex.controlplane.internal.fleet

import com.davils.kollect.core.MeterRegistry
import com.davils.kortex.controlplane.internal.cache.Cache
import com.davils.kortex.network.api.controlplane.model.ControlPlaneFleet
import com.davils.kortex.network.api.controlplane.model.ControlPlaneFleetCondition

private const val FLEET: String = "fleet"

internal fun MeterRegistry.observeFleets(fleets: Cache<ControlPlaneFleet>) {
    observedGauge(name = "kortex.controlplane.fleet.instances", configure = {
        description = "The instances of each fleet: how many are wanted, needed, registered, ready, draining and stale."
        labelKeys(FLEET, "state")
    }) {
        fleets.snapshot.items.values.forEach { fleet ->
            countsOf(fleet).forEach { (state, count) -> observe(count.toDouble(), fleet.metadata.name, state) }
        }
    }
    observedGauge(name = "kortex.controlplane.fleet.condition", configure = {
        description = "One for the condition each fleet is in, zero for every other."
        labelKeys(FLEET, "condition")
    }) {
        fleets.snapshot.items.values.forEach { fleet ->
            val current = fleet.status?.condition
            ControlPlaneFleetCondition.entries.forEach { condition ->
                val matching = listOf(current).count { found -> found == condition }
                observe(matching.toDouble(), fleet.metadata.name, condition.value)
            }
        }
    }
}

private fun countsOf(fleet: ControlPlaneFleet): Map<String, Int> {
    val wanted = mapOf("desired" to fleet.replicas, "required" to fleet.minReady)
    val status = fleet.status ?: return wanted
    val seen = mapOf(
        "registered" to status.registered,
        "ready" to status.ready,
        "draining" to status.draining,
        "stale" to status.stale,
    )
    return wanted + seen
}
