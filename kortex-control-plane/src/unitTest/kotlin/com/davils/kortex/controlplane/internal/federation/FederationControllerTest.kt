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

import com.davils.kollect.core.health.Health
import com.davils.kollect.core.health.HealthStatus
import com.davils.kortex.controlplane.ControlPlaneEvent
import com.davils.kortex.controlplane.fixture.PAYMENTS
import com.davils.kortex.controlplane.fixture.awaitThat
import com.davils.kortex.controlplane.fixture.fenceOf
import com.davils.kortex.controlplane.fixture.withParts
import com.davils.kortex.controlplane.internal.federation.fixture.FakePeers
import com.davils.kortex.controlplane.internal.federation.fixture.Federating
import com.davils.kortex.controlplane.internal.federation.fixture.OWN_CELL
import com.davils.kortex.controlplane.internal.federation.fixture.PEER_CELL
import com.davils.kortex.controlplane.internal.federation.fixture.PEER_DOMAIN
import com.davils.kortex.controlplane.internal.federation.fixture.bundleOf
import com.davils.kortex.controlplane.internal.federation.fixture.importedName
import com.davils.kortex.controlplane.internal.federation.fixture.importedNames
import com.davils.kortex.controlplane.internal.federation.fixture.importedSlices
import com.davils.kortex.controlplane.internal.federation.fixture.peered
import com.davils.kortex.controlplane.internal.federation.fixture.peeringOf
import com.davils.kortex.controlplane.internal.federation.fixture.sliceOf
import com.davils.kortex.controlplane.internal.federation.fixture.storedBundle
import com.davils.kortex.controlplane.internal.federation.fixture.withFederatedParts
import com.davils.kortex.controlplane.internal.fleet.FleetController
import com.davils.kortex.controlplane.internal.rollout.RolloutJudge
import com.davils.kortex.controlplane.internal.staged.StagedController
import com.davils.kortex.fixture.pki.TestFederation
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMetadata
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

private const val FIRST_SLICE: String = "orders-b-000"
private const val SECOND_SLICE: String = "orders-b-001"
private const val OWN_SLICE: String = "orders-own-000"
private const val OTHER_CELL: String = "cell-c"
private const val TTL_SECONDS: Int = 60
private const val DEFAULT_TTL_SECONDS: Int = 300

class FederationControllerTest : FunSpec({
    context("the federation of the leader") {
        test("takes the trust bundle of a peer once per sequence and imports the slices it offers of its imports") {
            val federation = TestFederation.create()
            val peer = federation.cell(PEER_DOMAIN)
            val events = mutableListOf<ControlPlaneEvent>()
            withFederatedParts(federation, report = { event -> events += event }) { parts, _ ->
                parts.peered(peeringOf(ttlSeconds = TTL_SECONDS))
                val offered = listOf(
                    sliceOf(FIRST_SLICE),
                    sliceOf(name = "payments-b-000", service = PAYMENTS),
                    sliceOf(name = "orders-c-002", cell = OTHER_CELL),
                )
                val peers = FakePeers(bundle = federation.bundleOf(peer, sequence = 1L), slices = offered)
                val controller = Federating(parts, peers).controller
                val fence = fenceOf(parts)
                controller.tick(fence)
                val stored = parts.storedBundle()
                stored?.sequence shouldBe 1L
                controller.tick(fence)
                parts.storedBundle() shouldBe stored
                parts.importedNames() shouldBe listOf(importedName(0))
                awaitThat { parts.bundleCache.snapshot.items.size == 1 }
                controller.health() shouldBe Health.Up
                peers.slices = listOf(sliceOf(SECOND_SLICE))
                controller.tick(fence)
                parts.importedNames() shouldBe listOf(importedName(1))
                peers.isBroken = true
                controller.tick(fence)
                parts.importedNames() shouldBe listOf(importedName(1))
                parts.storedBundle() shouldBe stored
                peers.slices = null
                controller.tick(fence)
                parts.importedNames() shouldBe listOf(importedName(1))
            }
            val peered = events.filter { event -> event.toString().startsWith("Peer") }
            peered.map { event -> event.toString() } shouldBe listOf(
                "PeerConnected($PEER_CELL)",
                "PeerLost($PEER_CELL)",
            )
        }

        test("keeps its imports while etcd fails and ages them by the default time to live of a peering") {
            withFederatedParts(TestFederation.create()) { parts, broken ->
                parts.peered(peeringOf())
                val given = Federating(parts, FakePeers(slices = listOf(sliceOf(FIRST_SLICE))))
                val fence = fenceOf(parts)
                given.controller.tick(fence)
                given.peers.slices = null
                broken.isBroken = true
                given.controller.tick(fence)
                broken.isBroken = false
                given.clock.now += DEFAULT_TTL_SECONDS.seconds
                awaitThat { parts.sliceCache.isSynced }
                given.controller.tick(fence)
                parts.importedNames() shouldBe emptyList()
            }
        }

        test("drops a bundle under the name of its own cell and keeps its own slices") {
            val federation = TestFederation.create()
            val bundle = federation.bundleOf(federation.cell(PEER_DOMAIN), sequence = 1L)
            withFederatedParts(federation) { parts, _ ->
                val named = bundle.copy(metadata = ControlPlaneMetadata(name = OWN_CELL), cell = OWN_CELL)
                parts.trustBundles.put(named)
                parts.endpointSlices.put(sliceOf(name = FIRST_SLICE, cell = OWN_CELL))
                val given = Federating(parts, FakePeers(bundle = null, slices = null))
                given.controller.tick(fenceOf(parts))
                parts.storedBundle(OWN_CELL).shouldBeNull()
                parts.importedNames() shouldBe listOf(FIRST_SLICE)
            }
        }

        test("judges no peer by bundles it does not know yet, and clears up from etcd without its caches") {
            withParts { parts, _ ->
                val given = Federating(parts, FakePeers(bundle = null, slices = null))
                parts.endpointSlices.put(sliceOf(FIRST_SLICE))
                coroutineScope {
                    val running = launch { parts.peeringCache.run() }
                    parts.peered(peeringOf())
                    given.controller.health() shouldBe Health.Up
                    given.controller.tick(fenceOf(parts))
                    parts.importedNames() shouldBe emptyList()
                    running.cancelAndJoin()
                }
            }
        }

        test("is degraded by a peer that offers nothing only while this instance leads") {
            val federation = TestFederation.create()
            val bundle = federation.bundleOf(federation.cell(PEER_DOMAIN), sequence = 1L)
            withFederatedParts(federation) { parts, _ ->
                parts.peered(peeringOf())
                val given = Federating(parts, FakePeers(bundle = bundle, slices = null))
                given.controller.tick(fenceOf(parts))
                awaitThat { parts.bundleCache.snapshot.items.size == 1 }
                given.controller.health().status shouldBe HealthStatus.Degraded
                given.clock.now += TTL_SECONDS.seconds
                given.controller.health() shouldBe Health.Up
                Federating(parts, given.peers).controller.health() shouldBe Health.Up
            }
        }

        test("marks the imports of a silent peer stale after half of their time to live and removes them after it") {
            withFederatedParts(TestFederation.create()) { parts, _ ->
                parts.peered(peeringOf(ttlSeconds = TTL_SECONDS))
                val given = Federating(parts, FakePeers(slices = listOf(sliceOf(FIRST_SLICE))))
                val fence = fenceOf(parts)

                suspend fun areStaleAfter(seconds: Int): List<Boolean> {
                    given.clock.now += seconds.seconds
                    given.controller.tick(fence)
                    val endpoints = parts.importedSlices().flatMap { slice -> slice.endpoints }
                    return endpoints.map { endpoint -> endpoint.conditions.stale }
                }
                given.controller.tick(fence)
                given.peers.slices = null
                areStaleAfter(TTL_SECONDS / 2 - 1) shouldBe listOf(false)
                areStaleAfter(1) shouldBe listOf(true)
                areStaleAfter(0) shouldBe listOf(true)
                areStaleAfter(TTL_SECONDS / 2) shouldBe emptyList()
            }
        }

        test("drops the imports and the trust bundle of a peer once its peering is deleted and keeps its own slices") {
            val federation = TestFederation.create()
            val peer = federation.cell(PEER_DOMAIN)
            withFederatedParts(federation) { parts, _ ->
                parts.peered(peeringOf(ttlSeconds = TTL_SECONDS))
                parts.endpointSlices.put(sliceOf(name = OWN_SLICE, cell = OWN_CELL))
                val bundle = federation.bundleOf(peer, sequence = 1L)
                val given = Federating(parts, FakePeers(bundle = bundle, slices = listOf(sliceOf(FIRST_SLICE))))
                val fence = fenceOf(parts)
                given.controller.tick(fence)
                parts.importedNames().toSet() shouldBe setOf(importedName(0), OWN_SLICE)
                parts.storedBundle()?.sequence shouldBe 1L
                parts.peerings.delete(name = PEER_CELL, version = null)
                awaitThat { PEER_CELL !in parts.peeringCache.snapshot.items }
                given.controller.tick(fence)
                parts.importedNames() shouldBe listOf(OWN_SLICE)
                parts.storedBundle().shouldBeNull()
            }
        }

        test("removes what is left of a former peer page by page while its cache does not know the slices") {
            val federation = TestFederation.create()
            val bundle = federation.bundleOf(federation.cell(PEER_DOMAIN), sequence = 1L)
            withParts { parts, _ ->
                coroutineScope {
                    parts.trustBundles.put(bundle)
                    parts.endpointSlices.put(sliceOf(FIRST_SLICE))
                    val given = Federating(parts, FakePeers(slices = emptyList()))
                    val fence = fenceOf(parts)
                    given.controller.tick(fence)
                    parts.importedNames() shouldBe listOf(FIRST_SLICE)
                    val following = launch { parts.peeringCache.run() }
                    awaitThat { parts.peeringCache.isSynced }
                    parts.sliceCache.isSynced shouldBe false
                    given.controller.tick(fence)
                    parts.importedNames() shouldBe emptyList()
                    following.cancelAndJoin()
                }
            }
        }

        test("does not wait for a silent peer longer than its patience and exchanges with the others meanwhile") {
            withFederatedParts(TestFederation.create()) { parts, _ ->
                parts.peered(peeringOf(cell = OTHER_CELL), peeringOf())
                val peers = FakePeers(slices = listOf(sliceOf(FIRST_SLICE)), silent = setOf(OTHER_CELL))
                val limits = FederationLimits(patience = 300.milliseconds)
                val controller = Federating(parts, peers, limits).controller
                val fence = fenceOf(parts)
                coroutineScope {
                    controller.start(this, fence)
                    controller.start(this, fence)
                    awaitThat {
                        parts.sliceCache.snapshot.items
                            .isNotEmpty()
                    }
                }
                parts.importedNames() shouldBe listOf(importedName(0))
                controller.health().status shouldBe HealthStatus.Degraded
                val began = TimeSource.Monotonic.markNow()
                withTimeout(20.seconds) { controller.tick(fence) }
                (began.elapsedNow() >= limits.patience) shouldBe true
            }
        }

        test("takes no peering with its own cell for a peer") {
            withFederatedParts(TestFederation.create()) { parts, _ ->
                parts.peered(peeringOf(cell = OWN_CELL))
                parts.endpointSlices.put(sliceOf(name = OWN_SLICE, cell = OWN_CELL))
                val given = Federating(parts, FakePeers(slices = emptyList()))
                given.controller.tick(fenceOf(parts))
                parts.importedNames() shouldBe listOf(OWN_SLICE)
                given.controller.health() shouldBe Health.Up
            }
        }

        test("runs apart from the other work of the leader and starts anew with every leadership") {
            withFederatedParts(TestFederation.create()) { parts, _ ->
                parts.peered(peeringOf())
                val given = Federating(parts, FakePeers(slices = null))
                val judge = RolloutJudge(
                    rollouts = parts.rollouts,
                    rolloutCache = parts.rolloutCache,
                    instanceCache = parts.instanceCache,
                    signals = parts.signals,
                    clock = given.clock,
                )
                val tasks = leaderTasks(
                    judge = judge,
                    staged = StagedController(parts = parts, clock = given.clock),
                    fleets = FleetController(parts = parts, clock = given.clock),
                    federation = given.controller,
                )
                tasks.map { task -> task.name } shouldBe listOf("rollouts", "configs", "fleets", "federation")
                val fence = fenceOf(parts)
                coroutineScope { tasks.forEach { task -> task.work(this, fence) } }
                parts.endpointSlices.put(sliceOf(FIRST_SLICE))
                given.clock.now += (DEFAULT_TTL_SECONDS - 1).seconds
                tasks.forEach { task -> task.begin() }
                given.controller.tick(fence)
                given.clock.now += 1.minutes
                given.controller.tick(fence)
                parts.importedNames() shouldBe listOf(FIRST_SLICE)
            }
        }
    }
})
