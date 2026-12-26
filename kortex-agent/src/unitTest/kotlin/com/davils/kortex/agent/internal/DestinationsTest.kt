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

package com.davils.kortex.agent.internal

import com.davils.kollect.core.meter.ExplicitBounds
import com.davils.kollect.core.meterRegistry
import com.davils.konnect.core.port.Port
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.agent.MeshDiscovery
import com.davils.kortex.agent.fixture.sliceOf
import com.davils.kortex.core.flags.bucketOf
import com.davils.kortex.network.api.controlplane.model.ControlPlaneSplit
import com.davils.kortex.network.api.controlplane.model.ControlPlaneSplitBy
import com.davils.kortex.network.client.Endpoint
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val PORT: Int = 9443
private const val TENTH: Int = 1_000
private const val DRAWS: Int = 100
private const val SERVICE: String = "orders"
private const val STABLE_HOST: String = "10.0.0.1"
private const val CANARY_HOST: String = "10.0.0.2"
private const val EXPECTED: Int = DRAWS / 10
private const val ALL: Int = 10_000
private const val CANARY_VERSION: String = "2.0.0"
private const val STABLE_VERSION: String = "1.0.0"
private const val FAST_BOUND: Double = 0.1
private const val SLOW_BOUND: Double = 1.0
private const val SERVED: Long = 90L
private const val FAILED: Long = 10L
private const val SHED: Long = 4L
private const val REQUESTS: String = "kapi.server.requests"
private const val DURATION: String = "kapi.server.request.duration"
private const val REFUSED: String = "kortex.server.admission.refused"
private const val MESH: String = "mesh"
private const val PUBLIC: String = "public"
private const val EXPOSURE: String = "exposure"
private const val CROWDED: Int = 25
private const val HALF: Int = 5_000
private const val CALLERS: Int = 40
private const val SEED: String = "orders-2"

private val stable: Endpoint = Endpoint.Mesh(host = STABLE_HOST, port = Port(PORT))
private val canary: Endpoint = Endpoint.Mesh(host = CANARY_HOST, port = Port(PORT))

private val SLOWEST = 5.seconds

class DestinationsTest : FunSpec({
    context("the destinations of a service") {
        test("are every endpoint without a split") {
            CellDestinations(all = listOf(stable, canary)).chosen(draw = 0.0) shouldBe listOf(stable, canary)
        }

        test("are the canary for draws below its weight and the old version for the others") {
            val split = CellDestinations(all = listOf(stable, canary), canary = listOf(canary), weight = TENTH)
            split.chosen(draw = 0.05) shouldBe listOf(canary)
            split.chosen(draw = 0.5) shouldBe listOf(stable)
            CellDestinations(all = listOf(canary), canary = listOf(canary), weight = 0).chosen(draw = 0.5) shouldBe
                listOf(canary)
            CellDestinations(all = listOf(stable), weight = TENTH).chosen(draw = 0.05) shouldBe listOf(stable)
        }

        test("send a tenth of the calls of the discovery to the canary") {
            val discovery = MeshDiscovery()
            val slice = sliceOf(SERVICE, STABLE_HOST, CANARY_HOST)
            val versioned = slice.copy(
                endpoints = slice.endpoints.mapIndexed { index, endpoint ->
                    endpoint.copy(version = STABLE_VERSION.takeIf { index == 0 } ?: CANARY_VERSION)
                },
                split = ControlPlaneSplit(canary = CANARY_VERSION, weight = TENTH),
            )
            discovery.replace(endpointsOf(mapOf(SERVICE to versioned), hostId = null))
            val chosen = List(DRAWS) { discovery.endpoints(SERVICE).single() }
            val toCanary = chosen.count { endpoint -> (endpoint as Endpoint.Mesh).host == CANARY_HOST }
            (toCanary in EXPECTED - 1..EXPECTED + 1) shouldBe true
            val gated = versioned.copy(
                split = ControlPlaneSplit(canary = CANARY_VERSION, weight = ALL, zones = listOf("zone-a")),
            )
            val outside = endpointsOf(mapOf(SERVICE to gated), hostId = null, zone = "zone-b").getValue(SERVICE)
            outside.cells.single().weight shouldBe 0
            val inside = endpointsOf(mapOf(SERVICE to gated), hostId = null, zone = "zone-a").getValue(SERVICE)
            inside.cells.single().weight shouldBe ALL
            val nowhere = endpointsOf(mapOf(SERVICE to gated), hostId = null).getValue(SERVICE)
            nowhere.cells.single().weight shouldBe 0
            val ungated = versioned.copy(
                split = ControlPlaneSplit(canary = CANARY_VERSION, weight = ALL, zones = emptyList()),
            )
            val everywhere = endpointsOf(mapOf(SERVICE to ungated), hostId = null).getValue(SERVICE)
            everywhere.cells.single().weight shouldBe ALL
        }
    }

    context("a split by callers") {
        test("sends every call of a caller in its bucket to the canary and none of a caller outside it") {
            val slice = sliceOf(SERVICE, STABLE_HOST, CANARY_HOST)
            val versioned = slice.copy(
                endpoints = slice.endpoints.mapIndexed { index, endpoint ->
                    endpoint.copy(version = STABLE_VERSION.takeIf { index == 0 } ?: CANARY_VERSION)
                },
                split = ControlPlaneSplit(
                    canary = CANARY_VERSION,
                    weight = HALF,
                    splitBy = ControlPlaneSplitBy.CALLERS,
                    seed = SEED,
                ),
            )
            val callers = List(CALLERS) { index -> "instance-$index" }
            val weights = callers.associateWith { caller ->
                val found = endpointsOf(mapOf(SERVICE to versioned), hostId = null, caller = caller)
                found
                    .getValue(SERVICE)
                    .cells
                    .single()
                    .weight
            }
            weights.forEach { (caller, weight) ->
                val isInside = bucketOf(salt = SEED, key = caller) < HALF
                weight shouldBe (ALL.takeIf { isInside } ?: 0)
            }
            weights.values.toSet() shouldBe setOf(0, ALL)
            val unnamed = versioned.copy(
                split = ControlPlaneSplit(
                    canary = CANARY_VERSION,
                    weight = bucketOf(salt = "", key = "") + 1,
                    splitBy = ControlPlaneSplitBy.CALLERS,
                ),
            )
            val found = endpointsOf(mapOf(SERVICE to unnamed), hostId = null).getValue(SERVICE)
            found.cells.single().weight shouldBe ALL
        }
    }

    context("the signals of the server") {
        test("are none before the server served a call") {
            signalsOf(meterRegistry()).requests shouldBe 0L
        }

        test("count the calls of the mesh, leave out the overload refusals and sum the buckets of their latency") {
            val meters = meterRegistry()
            val requests = meters
                .counter(
                    REQUESTS,
                ) { labelKeys("operation", "outcome", EXPOSURE) }
                .family
            requests.with("pay", "success", MESH).add(SERVED)
            requests.with("pay", "server_error", MESH).add(FAILED)
            requests.with("pay", "server_error", PUBLIC).add(FAILED)
            val refused = meters.counter(REFUSED) { labelKeys("listener", "reason") }.family
            refused.with(MESH, "overload").add(SHED)
            refused.with(MESH, "deadline").add(SHED)
            val timer = meters.timer(DURATION) {
                labelKeys("operation", EXPOSURE)
                bounds = ExplicitBounds.of(FAST_BOUND, SLOW_BOUND)
            }
            val durations = timer.family
            durations.with("pay", MESH).record(50.milliseconds)
            durations.with("pay", "ipc").record(500.milliseconds)
            durations.with("pay", PUBLIC).record(SLOWEST)
            val signals = signalsOf(meters)
            signals.requests shouldBe SERVED + FAILED - SHED
            signals.errors shouldBe FAILED - SHED
            signals.latencyBounds shouldBe listOf(FAST_BOUND, SLOW_BOUND)
            signals.latencyCounts shouldBe listOf(1L, 1L, 0L)
        }

        test("subtract only what the mesh refused, and carry no latency with more buckets than a report may have") {
            val meters = meterRegistry()
            val requests = meters.counter(REQUESTS) { labelKeys("outcome", EXPOSURE) }.family
            requests.with("success", MESH).add(SERVED)
            val refused = meters.counter(REFUSED) { labelKeys("listener", "reason") }.family
            refused.with(PUBLIC, "overload").add(SHED)
            signalsOf(meters).latencyBounds shouldBe null
            val timer = meters.timer(DURATION) {
                labelKeys(EXPOSURE)
                bounds = ExplicitBounds.of(*DoubleArray(CROWDED) { index -> index + SLOW_BOUND })
            }
            timer.family.with(MESH).record(SLOWEST)
            val signals = signalsOf(meters)
            signals.requests shouldBe SERVED
            signals.latencyBounds shouldBe null
            signals.latencyCounts shouldBe null
        }
    }
})
