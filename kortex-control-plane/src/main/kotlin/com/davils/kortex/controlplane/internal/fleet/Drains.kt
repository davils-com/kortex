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

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.controlplane.ControlPlaneEvent
import com.davils.kortex.controlplane.ControlPlaneFailure
import com.davils.kortex.controlplane.internal.registry.Kinds
import com.davils.kortex.controlplane.internal.registry.Listed
import com.davils.kortex.controlplane.internal.registry.Resources
import com.davils.kortex.controlplane.internal.registry.Stored
import com.davils.kortex.controlplane.internal.registry.encoded
import com.davils.kortex.controlplane.internal.registry.then
import com.davils.kortex.network.api.controlplane.model.ControlPlaneFleet
import com.davils.kortex.network.api.controlplane.model.ControlPlaneInstance
import com.davils.kvant.core.EtcdClient
import com.davils.kvant.core.failure.attempt

internal class Drains(
    private val client: EtcdClient,
    private val instances: Resources<ControlPlaneInstance>,
    private val fleets: Resources<ControlPlaneFleet>,
    private val report: (ControlPlaneEvent) -> Unit,
) {
    suspend fun order(name: String, by: String): Outcome<Unit, ControlPlaneFailure> {
        repeat(ATTEMPTS) {
            val tried = tried(name, by)
            if (tried != null) return tried
        }
        return Outcome.Failure(ControlPlaneFailure.Unavailable)
    }

    private suspend fun tried(name: String, by: String): Outcome<Unit, ControlPlaneFailure>? =
        when (val found = instances.get(name)) {
            is Outcome.Success -> {
                val isOrdered = found.value.resource.status.draining == true
                Outcome.Success(Unit).takeIf { isOrdered } ?: weighed(found.value, by)
            }

            is Outcome.Failure -> {
                found
            }
        }

    private suspend fun weighed(
        leaving: Stored<ControlPlaneInstance>,
        by: String,
    ): Outcome<Unit, ControlPlaneFailure>? {
        val fleet = fleets.get(leaving.resource.spec.service)
        val isUnknown = fleet is Outcome.Failure && fleet.failure != ControlPlaneFailure.Missing
        if (isUnknown) return Outcome.Failure(ControlPlaneFailure.Unavailable)
        val stored = fleet.getOrNull()
        val kept = stored?.resource
        return when (val listed = instances.list()) {
            is Outcome.Success -> ordered(leaving = leaving, fleet = kept, listed = listed.value, by = by)
            is Outcome.Failure -> listed
        }
    }

    private suspend fun ordered(
        leaving: Stored<ControlPlaneInstance>,
        fleet: ControlPlaneFleet?,
        listed: Listed<ControlPlaneInstance>,
        by: String,
    ): Outcome<Unit, ControlPlaneFailure>? {
        val instance = leaving.resource
        val name = instance.metadata.name
        val staying = listed.items.count { other ->
            other.spec.service == instance.spec.service && other.metadata.name != name && isTaking(other)
        }
        val needed = fleet?.minReady ?: 0
        val isBreaking = isTaking(instance) && staying < needed
        if (isBreaking) return Outcome.Failure(ControlPlaneFailure.Conflict)
        val written = written(leaving, fleet)
        val isOrdered = written.getOrNull() == true
        if (isOrdered) {
            report(ControlPlaneEvent.DrainOrdered(instance = name, service = instance.spec.service, by = by))
        }
        return when (written) {
            is Outcome.Success -> Outcome.Success(Unit).takeIf { isOrdered }
            is Outcome.Failure -> written
        }
    }

    private suspend fun written(
        leaving: Stored<ControlPlaneInstance>,
        fleet: ControlPlaneFleet?,
    ): Outcome<Boolean, ControlPlaneFailure> {
        val instance = leaving.resource
        val key = Kinds.instances.keyOf(instance.metadata.name)
        val fleetKey = Kinds.fleets.keyOf(instance.spec.service)
        val draining = Kinds.instances.encoded(instance.copy(status = instance.status.copy(draining = true)))
        val known = fleet?.metadata
        val written = attempt {
            client.kv.txn {
                whenever {
                    modRevision(key) eq (instance.metadata.resourceVersion ?: ABSENT)
                    modRevision(fleetKey) eq (known?.resourceVersion ?: ABSENT)
                }
                then {
                    put(key = key, value = draining) { lease = leaving.lease ?: ABSENT }
                    fleet?.let { kept -> put(key = fleetKey, value = Kinds.fleets.encoded(kept)) }
                }
            }
        }
        return written.then { done -> Outcome.Success(done.isSucceeded) }
    }

    private companion object {
        private const val ATTEMPTS: Int = 5
        private const val ABSENT: Long = 0L
    }
}
