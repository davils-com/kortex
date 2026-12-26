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

import com.davils.kollect.core.meterRegistry
import com.davils.kollect.core.snapshot.GaugePoint
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.controlplane.ControlPlaneEvent
import com.davils.kortex.controlplane.ControlPlaneFailure
import com.davils.kortex.controlplane.fixture.FIRST
import com.davils.kortex.controlplane.fixture.ORDERS
import com.davils.kortex.controlplane.fixture.PAYMENTS
import com.davils.kortex.controlplane.fixture.SECOND
import com.davils.kortex.controlplane.fixture.Ticking
import com.davils.kortex.controlplane.fixture.awaitThat
import com.davils.kortex.controlplane.fixture.fenceOf
import com.davils.kortex.controlplane.fixture.fleetOf
import com.davils.kortex.controlplane.fixture.instanceOf
import com.davils.kortex.controlplane.fixture.withCaches
import com.davils.kortex.controlplane.fixture.withParts
import com.davils.kortex.controlplane.fixture.withStoppedCaches
import com.davils.kortex.controlplane.internal.api.Parts
import com.davils.kortex.controlplane.internal.registry.Fence
import com.davils.kortex.network.api.controlplane.model.ControlPlaneConditions
import com.davils.kortex.network.api.controlplane.model.ControlPlaneEndpointSlice
import com.davils.kortex.network.api.controlplane.model.ControlPlaneFleet
import com.davils.kortex.network.api.controlplane.model.ControlPlaneFleetStatus
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMetadata
import com.davils.kortex.network.api.controlplane.model.ControlPlaneOrigin
import com.davils.kortex.network.api.controlplane.model.ControlPlaneSliceEndpoint
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import kotlinx.io.bytestring.encodeToByteString
import kotlin.time.Instant

private const val SPEC_TIMEOUT: Long = 60_000L
private const val CELL: String = "default"
private const val INSTANCES_METER: String = "kortex.controlplane.fleet.instances"
private const val CONDITION_METER: String = "kortex.controlplane.fleet.condition"

private val start: Instant = Instant.fromEpochSeconds(1_800_000_000L)

private fun sliceOf(name: String, cell: String): ControlPlaneEndpointSlice = ControlPlaneEndpointSlice(
    metadata = ControlPlaneMetadata(name = name),
    service = ORDERS,
    origin = ControlPlaneOrigin(cell = cell, region = "default"),
    endpoints = listOf(
        ControlPlaneSliceEndpoint(
            instance = "lost-$cell",
            version = "1.0.0",
            conditions = ControlPlaneConditions(serving = false, stale = true),
        ),
    ),
)

private suspend fun Parts.fleetOfOrders(): ControlPlaneFleet {
    val stored = checkNotNull(fleets.get(ORDERS).getOrNull())
    return stored.resource
}

private suspend fun Parts.statusOfOrders(): ControlPlaneFleetStatus? = fleetOfOrders().status

private fun reportingTo(seen: MutableList<String>): (ControlPlaneEvent) -> Unit = { event ->
    if (event is ControlPlaneEvent.FleetTransitioned) seen += event.toString()
}

private suspend fun Parts.awaitCounted(instances: Int) = awaitThat {
    instanceCache.snapshot.items.size == instances && fleetCache.snapshot.items.size == 1
}

class FleetControllerTest : FunSpec({
    timeout = SPEC_TIMEOUT

    context("the fleets of a cell") {
        test("tell what the control plane sees, and every change of their condition is published once") {
            val seen = mutableListOf<String>()
            withCaches(reportingTo(seen)) { parts ->
                val controller = FleetController(parts = parts, clock = Ticking(start))
                val fence = fenceOf(parts)
                controller.tick(fence)
                parts.fleets.put(fleetOf(replicas = 2, minReady = 1))
                parts.instances.put(instanceOf(FIRST))
                parts.instances.put(instanceOf("elsewhere", service = PAYMENTS))
                parts.endpointSlices.put(sliceOf(name = "own", cell = CELL))
                parts.endpointSlices.put(sliceOf(name = "imported", cell = "other"))
                parts.awaitCounted(instances = 2)
                awaitThat { parts.sliceCache.snapshot.items.size == 2 }
                controller.tick(fence)
                val degraded = checkNotNull(parts.statusOfOrders())
                listOf(degraded.registered, degraded.ready, degraded.stale) shouldBe listOf(1, 1, 1)
                degraded.since shouldBe start.toEpochMilliseconds()
                val counted = parts.fleetOfOrders()
                controller.tick(fence)
                parts.fleetOfOrders() shouldBe counted
                parts.instances.put(instanceOf(SECOND))
                parts.awaitCounted(instances = 3)
                controller.tick(fence)
                parts.statusOfOrders()?.ready shouldBe 2
                seen shouldBe listOf("FleetTransitioned(orders, degraded)", "FleetTransitioned(orders, met)")
            }
        }

        test("are left alone by a leader that lost its lead and before the caches hold what etcd holds") {
            withCaches { parts ->
                parts.fleets.put(fleetOf(replicas = 1, minReady = 1))
                awaitThat { parts.fleetCache.snapshot.items.size == 1 }
                val stale = Fence(key = "/kortex/test/elsewhere".encodeToByteString(), revision = 1L)
                FleetController(parts = parts, clock = Ticking(start)).tick(stale)
                parts.statusOfOrders() shouldBe null
                parts.fleets.delete(ORDERS, null)
                FleetController(parts = parts, clock = Ticking(start)).tick(fenceOf(parts))
            }
            withParts { parts, _ ->
                parts.fleets.put(fleetOf(replicas = 1, minReady = 1))
                FleetController(parts = parts, clock = Ticking(start)).tick(fenceOf(parts))
                parts.statusOfOrders() shouldBe null
            }
        }
    }

    context("a fleet that was deleted while the cache of the leader still holds it") {
        test("is not written again") {
            val events = mutableListOf<ControlPlaneEvent>()
            withStoppedCaches(
                report = { event -> events += event },
                seen = { parts ->
                    parts.fleets.put(fleetOf(replicas = 1, minReady = 1))
                    awaitThat { parts.fleetCache.snapshot.items.size == 1 && parts.caches.all { it.isSynced } }
                },
            ) { parts ->
                parts.fleets.delete(name = ORDERS, version = null)
                FleetController(parts = parts, clock = Ticking(start)).tick(fenceOf(parts))
                parts.fleets.get(ORDERS) shouldBe Outcome.Failure(ControlPlaneFailure.Missing)
            }
            events.filterIsInstance<ControlPlaneEvent.LeaderWorkFailed>() shouldBe emptyList()
        }
    }

    context("the meters of the fleets") {
        test("show what is wanted at once and what is seen once it was counted") {
            withCaches { parts ->
                val meters = meterRegistry()
                meters.observeFleets(parts.fleetCache)
                parts.fleets.put(fleetOf(replicas = 2, minReady = 1))
                awaitThat { parts.fleetCache.snapshot.items.size == 1 }

                fun valuesOf(name: String): List<Double> {
                    val families = meters.snapshot().families
                    val family = families.single { found -> found.descriptor.name.value == name }
                    return family.points.map { point -> (point as GaugePoint).value }
                }
                valuesOf(INSTANCES_METER) shouldContainExactlyInAnyOrder listOf(2.0, 1.0)
                valuesOf(CONDITION_METER).sum() shouldBe 0.0
                parts.instances.put(instanceOf(FIRST))
                parts.awaitCounted(instances = 1)
                FleetController(parts = parts, clock = Ticking(start)).tick(fenceOf(parts))
                awaitThat {
                    val held = parts.fleetCache.snapshot.items
                    held.values.single().status != null
                }
                valuesOf(INSTANCES_METER) shouldContainExactlyInAnyOrder listOf(2.0, 1.0, 1.0, 1.0, 0.0, 0.0)
                valuesOf(CONDITION_METER).sum() shouldBe 1.0
            }
        }
    }
})
