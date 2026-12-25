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

import com.davils.konnect.core.port.Port
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.random.SecureEntropy
import com.davils.kortex.agent.MeshDiscovery
import com.davils.kortex.network.api.controlplane.model.ControlPlaneConditions
import com.davils.kortex.network.api.controlplane.model.ControlPlaneEndpointSlice
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMeshEndpoint
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMetadata
import com.davils.kortex.network.api.controlplane.model.ControlPlaneOrigin
import com.davils.kortex.network.api.controlplane.model.ControlPlaneSliceEndpoint
import com.davils.kortex.network.api.controlplane.model.ControlPlaneSplit
import com.davils.kortex.network.client.Balancing
import com.davils.kortex.network.client.Endpoint
import com.davils.kortex.network.client.EndpointPicker
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import kotlin.time.TimeSource

private const val PAYMENTS: String = "payments"
private const val NODE: String = "node-1"
private const val PORT: Int = 8444
private const val CALLS: Int = 100
private const val MOST: Int = 9_000
private const val HALF: Int = 5_000
private const val ALL: Int = 10_000
private const val OLD: String = "1.0.0"
private const val NEW: String = "2.0.0"
private const val HERE: String = "cell-a"
private const val THERE: String = "cell-b"
private const val EUROPE: String = "eu"
private const val AMERICA: String = "us"
private const val LOCAL_OLD: String = "10.0.0.1"
private const val LOCAL_NEW: String = "10.0.0.2"
private const val PEER: String = "10.0.1.1"

private val expected: IntRange = 85..95

private fun endpointAt(host: String, version: String, isStale: Boolean = false): ControlPlaneSliceEndpoint =
    ControlPlaneSliceEndpoint(
        instance = host,
        mesh = ControlPlaneMeshEndpoint(host, PORT),
        ipc = "user:payments",
        host = NODE.takeIf { host == PEER },
        version = version,
        conditions = ControlPlaneConditions(serving = !isStale, stale = isStale),
    )

private fun sliceIn(
    cell: String,
    region: String,
    split: ControlPlaneSplit?,
    vararg endpoints: ControlPlaneSliceEndpoint,
): ControlPlaneEndpointSlice = ControlPlaneEndpointSlice(
    metadata = ControlPlaneMetadata(name = "payments-$cell"),
    service = PAYMENTS,
    origin = ControlPlaneOrigin(cell = cell, region = region),
    endpoints = endpoints.toList(),
    split = split,
)

private fun splitOf(weight: Int): ControlPlaneSplit = ControlPlaneSplit(canary = NEW, weight = weight)

private suspend fun calledHosts(vararg slices: ControlPlaneEndpointSlice): Map<String?, Int> {
    val discovery = MeshDiscovery()
    val known = slices.associateBy { slice -> slice.metadata.name }
    discovery.replace(endpointsOf(slices = known, hostId = NODE, cell = HERE))
    val picker = EndpointPicker(Balancing.RoundRobin, SecureEntropy, TimeSource.Monotonic)
    val picked = List(CALLS) {
        picker.pick(endpoints = discovery.endpoints(PAYMENTS), zone = null, cell = HERE, region = EUROPE)
    }
    return picked.groupingBy { endpoint -> (endpoint as? Endpoint.Mesh)?.host }.eachCount()
}

class PeerSplitTest : FunSpec({
    context("a service that runs in the own cell and in a peer cell") {
        val old = endpointAt(host = LOCAL_OLD, version = OLD)
        val new = endpointAt(host = LOCAL_NEW, version = NEW)
        val local = sliceIn(cell = HERE, region = EUROPE, split = null, old)

        test("is called in the own cell however the rollout of the peer cell goes, and whatever version runs here") {
            listOf(AMERICA, EUROPE).forEach { region ->
                listOf(null, MOST, ALL, 0).forEach { weight ->
                    val split = weight?.let(::splitOf)
                    val peer = sliceIn(
                        cell = THERE,
                        region = region,
                        split = split,
                        endpointAt(host = PEER, version = NEW),
                    )
                    calledHosts(peer, local) shouldBe mapOf(LOCAL_OLD to CALLS)
                    val updated = sliceIn(cell = HERE, region = EUROPE, split = null, new)
                    val lagging = sliceIn(
                        cell = THERE,
                        region = region,
                        split = split,
                        endpointAt(host = PEER, version = OLD),
                    )
                    calledHosts(lagging, updated) shouldBe mapOf(LOCAL_NEW to CALLS)
                }
            }
        }

        test("follows the rollout of the own cell while one runs in both") {
            val rolling = sliceIn(cell = HERE, region = EUROPE, split = splitOf(MOST), old, new)
            val peer = sliceIn(
                cell = THERE,
                region = EUROPE,
                split = splitOf(HALF),
                endpointAt(host = PEER, version = NEW),
            )
            val called = calledHosts(peer, rolling)
            called.keys shouldBe setOf(LOCAL_OLD, LOCAL_NEW)
            (called.getValue(LOCAL_NEW) in expected) shouldBe true
        }

        test("sends no call to an excluded version unless nothing else is left") {
            val split = ControlPlaneSplit(canary = "3.0.0", weight = 0, excluded = listOf(NEW))
            val rolling = sliceIn(cell = HERE, region = EUROPE, split = split, old, new)
            calledHosts(rolling) shouldBe mapOf(LOCAL_OLD to CALLS)
            val alone = sliceIn(cell = HERE, region = EUROPE, split = split, new)
            calledHosts(alone) shouldBe mapOf(LOCAL_NEW to CALLS)
        }

        test("stays on its own lost instances unless a peer cell may take the calls") {
            val lost = sliceIn(
                cell = HERE,
                region = EUROPE,
                split = null,
                endpointAt(host = LOCAL_OLD, version = OLD, isStale = true),
            )
            val far = sliceIn(cell = THERE, region = AMERICA, split = null, endpointAt(host = PEER, version = OLD))
            calledHosts(lost, far) shouldBe mapOf(LOCAL_OLD to CALLS)
            val near = sliceIn(cell = THERE, region = EUROPE, split = null, endpointAt(host = PEER, version = OLD))
            calledHosts(lost, near) shouldBe mapOf(PEER to CALLS)
        }

        test("is never reached over IPC in the peer cell, even on a host of the same name") {
            val peer = sliceIn(cell = THERE, region = EUROPE, split = null, endpointAt(host = PEER, version = OLD))
            val found = endpointsOf(slices = mapOf(PAYMENTS to peer), hostId = NODE, cell = HERE)
            found.getValue(PAYMENTS).all shouldBe listOf(Endpoint.Mesh(PEER, Port(PORT)))
            val own = sliceIn(cell = HERE, region = EUROPE, split = null, endpointAt(host = PEER, version = OLD))
            val local = endpointsOf(slices = mapOf(PAYMENTS to own), hostId = NODE, cell = HERE)
            local.getValue(PAYMENTS).all.map { endpoint -> endpoint is Endpoint.Ipc } shouldContain true
        }
    }
})
