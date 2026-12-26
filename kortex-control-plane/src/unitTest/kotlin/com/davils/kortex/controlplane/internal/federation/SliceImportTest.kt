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

package com.davils.kortex.controlplane.internal.federation

import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.controlplane.ControlPlaneEvent
import com.davils.kortex.controlplane.fixture.PAYMENTS
import com.davils.kortex.controlplane.fixture.fenceOf
import com.davils.kortex.controlplane.internal.controller.Slicing
import com.davils.kortex.controlplane.internal.federation.fixture.FakePeers
import com.davils.kortex.controlplane.internal.federation.fixture.Federating
import com.davils.kortex.controlplane.internal.federation.fixture.OWN_CELL
import com.davils.kortex.controlplane.internal.federation.fixture.PEER_CELL
import com.davils.kortex.controlplane.internal.federation.fixture.importedName
import com.davils.kortex.controlplane.internal.federation.fixture.importedNames
import com.davils.kortex.controlplane.internal.federation.fixture.importedSlices
import com.davils.kortex.controlplane.internal.federation.fixture.peered
import com.davils.kortex.controlplane.internal.federation.fixture.peeringOf
import com.davils.kortex.controlplane.internal.federation.fixture.sliceOf
import com.davils.kortex.controlplane.internal.federation.fixture.withFederatedParts
import com.davils.kortex.fixture.pki.TestFederation
import com.davils.kortex.network.api.controlplane.model.ControlPlaneEndpointSlice
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMeshEndpoint
import com.davils.kortex.network.api.controlplane.model.ControlPlaneOrigin
import com.davils.kortex.network.api.controlplane.model.ControlPlaneSplit
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private const val REGION: String = "eu"
private const val OTHER_CELL: String = "cell-c"
private const val SHARED: Int = 4
private const val HELD: Int = 5
private const val LAST: Int = 6

private fun slicesNamed(range: IntRange, cell: String = PEER_CELL): List<ControlPlaneEndpointSlice> =
    range.map { index -> sliceOf(name = "orders-x-00$index", cell = cell) }

class SliceImportTest : FunSpec({
    context("the slices a peer offers") {
        test("get names of their own, so that they never take the name of a slice of this cell or of a third one") {
            withFederatedParts(TestFederation.create()) { parts, _ ->
                parts.peered(peeringOf())
                val taken = Slicing.nameOf(cell = OWN_CELL, service = PAYMENTS, index = 0)
                val third = importedName(index = 0, cell = OTHER_CELL)
                val offered = listOf(sliceOf(taken), sliceOf(third))
                val given = Federating(parts, FakePeers(slices = offered))
                given.controller.tick(fenceOf(parts))
                parts.importedNames() shouldBe listOf(importedName(0))
                val own = sliceOf(name = taken, service = PAYMENTS, cell = OWN_CELL)
                (parts.endpointSlices.put(own) is Outcome.Success) shouldBe true
            }
        }

        test("are placed in the region of the peering, without the hosts and IPC addresses of the peer") {
            withFederatedParts(TestFederation.create()) { parts, _ ->
                parts.peered(peeringOf().copy(region = REGION))
                val offered = sliceOf("orders-b-000")
                val local = offered.endpoints.map { endpoint -> endpoint.copy(host = "node-1", ipc = "user:orders") }
                val claimed = ControlPlaneOrigin(cell = PEER_CELL, region = OWN_CELL)
                val peers = FakePeers(slices = listOf(offered.copy(origin = claimed, endpoints = local)))
                val controller = Federating(parts, peers).controller
                val fence = fenceOf(parts)
                controller.tick(fence)
                val stored = parts.importedSlices().single()
                stored.origin shouldBe ControlPlaneOrigin(cell = PEER_CELL, region = REGION)
                stored.endpoints.map { endpoint -> endpoint.host to endpoint.ipc } shouldBe listOf(null to null)
                val peering = parts.peeringCache.snapshot.items
                    .getValue(PEER_CELL)
                parts.peered(peering.copy(region = null))
                controller.tick(fence)
                parts.importedSlices().map { slice -> slice.origin.region } shouldBe listOf(PEER_CELL)
            }
        }

        test("are written only when they change") {
            withFederatedParts(TestFederation.create()) { parts, _ ->
                parts.peered(peeringOf())
                val split = ControlPlaneSplit(canary = "2.0.0", weight = 1)
                val given = Federating(parts, FakePeers(slices = slicesNamed(0..1).map { it.copy(split = split) }))
                val fence = fenceOf(parts)
                given.controller.tick(fence)
                val before = parts.importedSlices()
                before.size shouldBe 2
                given.controller.tick(fence)
                parts.importedSlices() shouldBe before
                given.peers.slices = given.peers.slices
                    .orEmpty()
                    .take(1) +
                    slicesNamed(1..1)
                given.controller.tick(fence)
                val after = parts.importedSlices()
                after.single { slice -> slice.metadata.name == importedName(0) } shouldBe
                    before.single { slice -> slice.metadata.name == importedName(0) }
                after.map { slice -> slice.split }.toSet() shouldBe setOf(split, null)
            }
        }

        test("are left out when they have no endpoint on the mesh or break the contract") {
            val events = mutableListOf<ControlPlaneEvent>()
            withFederatedParts(TestFederation.create(), report = { event -> events += event }) { parts, _ ->
                parts.peered(peeringOf())
                val good = sliceOf("orders-b-000")
                val empty = sliceOf(name = "orders-b-001", instances = emptyList())
                val given = Federating(parts, FakePeers(slices = listOf(good, empty)))
                val fence = fenceOf(parts)
                given.controller.tick(fence)
                parts.importedNames() shouldBe listOf(importedName(0))
                events.map { event -> event.toString() }.count { text -> "PeerImportLimited" in text } shouldBe 0
                val unreachable = sliceOf("orders-b-002")
                val portless = ControlPlaneMeshEndpoint(host = "10.0.1.1", port = 0)
                val bad = listOf(
                    unreachable.copy(endpoints = unreachable.endpoints.map { it.copy(mesh = null) }),
                    unreachable.copy(endpoints = unreachable.endpoints.map { it.copy(mesh = portless) }),
                    sliceOf("orders-b"),
                    sliceOf("orders-b-064"),
                )
                given.peers.slices = bad + good
                given.controller.tick(fence)
                given.controller.tick(fence)
                parts.importedNames() shouldBe listOf(importedName(0))
                val limited = events.filterIsInstance<ControlPlaneEvent.PeerImportLimited>()
                limited.map { event -> event.cell } shouldBe listOf(PEER_CELL)
            }
        }

        test("beyond the share of a peer cost no slice it still offers and none of another peer") {
            withFederatedParts(TestFederation.create()) { parts, _ ->
                parts.peered(peeringOf(), peeringOf(cell = OTHER_CELL))
                val other = slicesNamed(0..1, cell = OTHER_CELL)
                val given = Federating(
                    parts = parts,
                    peers = FakePeers(slices = slicesNamed(HELD..LAST) + other),
                    limits = FederationLimits(endpoints = SHARED),
                )
                val fence = fenceOf(parts)
                given.controller.tick(fence)
                val others = setOf(importedName(0, cell = OTHER_CELL), importedName(1, cell = OTHER_CELL))
                parts.importedNames().toSet() shouldBe others + importedName(HELD) + importedName(LAST)
                given.peers.slices = slicesNamed(0..LAST) + other
                given.controller.tick(fence)
                parts.importedNames().toSet() shouldBe others + importedName(HELD) + importedName(LAST)
                given.peers.slices = slicesNamed(0..HELD) + other
                given.controller.tick(fence)
                parts.importedNames().toSet() shouldBe others + importedName(0) + importedName(HELD)
                val few = Federating(
                    parts = parts,
                    peers = FakePeers(slices = slicesNamed(0..HELD) + other),
                    limits = FederationLimits(slices = 2),
                )
                few.controller.tick(fence)
                parts.importedNames().toSet() shouldBe others + importedName(0) + importedName(HELD)
            }
        }

        test("are told as work that failed while etcd refuses to write or to remove them, and follow later") {
            val events = mutableListOf<ControlPlaneEvent>()
            withFederatedParts(TestFederation.create(), report = { event -> events += event }) { parts, broken ->
                parts.peered(peeringOf())
                val given = Federating(parts, FakePeers(slices = slicesNamed(0..0)))
                val fence = fenceOf(parts)
                val failures = { events.filterIsInstance<ControlPlaneEvent.LeaderWorkFailed>().size }
                broken.failing = setOf("txn")
                given.controller.tick(fence)
                failures() shouldBe 1
                broken.failing = emptySet()
                given.controller.tick(fence)
                parts.importedNames() shouldBe listOf(importedName(0))
                given.peers.slices = emptyList()
                broken.failing = setOf("txn")
                given.controller.tick(fence)
                failures() shouldBe 2
                broken.failing = emptySet()
                given.controller.tick(fence)
                parts.importedNames() shouldBe emptyList()
            }
        }

        test("connect the peer only when they are those of the cell the peering names") {
            val events = mutableListOf<ControlPlaneEvent>()
            withFederatedParts(TestFederation.create(), report = { event -> events += event }) { parts, _ ->
                parts.peered(peeringOf())
                val given = Federating(parts, FakePeers(slices = slicesNamed(0..0, cell = OTHER_CELL)))
                val fence = fenceOf(parts)
                given.controller.tick(fence)
                val connected = { events.filterIsInstance<ControlPlaneEvent.PeerConnected>() }
                connected() shouldBe emptyList()
                given.peers.slices = emptyList()
                given.controller.tick(fence)
                connected().size shouldBe 1
            }
        }
    }

    context("the name of an imported slice") {
        test("stays within the length of a name and apart from every name of an own slice") {
            val service = "a".repeat(63)
            val imported = importedName(index = Slicing.MAX_SLICES - 1, service = service)
            (imported.length <= service.length) shouldBe true
            Slicing.indexOf(imported) shouldBe null
        }
    }
})
