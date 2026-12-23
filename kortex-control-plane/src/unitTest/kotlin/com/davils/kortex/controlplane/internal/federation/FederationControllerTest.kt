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
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.controlplane.ControlPlaneEvent
import com.davils.kortex.controlplane.fixture.PAYMENTS
import com.davils.kortex.controlplane.fixture.TRUST_DOMAIN
import com.davils.kortex.controlplane.fixture.Ticking
import com.davils.kortex.controlplane.fixture.awaitThat
import com.davils.kortex.controlplane.fixture.fenceOf
import com.davils.kortex.controlplane.fixture.withParts
import com.davils.kortex.controlplane.internal.api.Parts
import com.davils.kortex.controlplane.internal.federation.fixture.FakePeers
import com.davils.kortex.controlplane.internal.federation.fixture.OWN_CELL
import com.davils.kortex.controlplane.internal.federation.fixture.PEER_CELL
import com.davils.kortex.controlplane.internal.federation.fixture.PEER_DOMAIN
import com.davils.kortex.controlplane.internal.federation.fixture.bundleOf
import com.davils.kortex.controlplane.internal.federation.fixture.peeringOf
import com.davils.kortex.controlplane.internal.federation.fixture.sliceOf
import com.davils.kortex.controlplane.internal.federation.fixture.withFederatedParts
import com.davils.kortex.controlplane.internal.fleet.FleetController
import com.davils.kortex.controlplane.internal.rollout.RolloutJudge
import com.davils.kortex.controlplane.internal.staged.StagedController
import com.davils.kortex.fixture.pki.TestFederation
import com.davils.krypt.spiffe.TrustDomain
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private const val FIRST_SLICE: String = "orders-b-000"
private const val SECOND_SLICE: String = "orders-b-001"
private const val OWN_SLICE: String = "orders-own-000"
private const val TTL_SECONDS: Int = 60
private const val DEFAULT_TTL_SECONDS: Int = 300

private suspend fun Parts.sliceNames(): List<String> {
    val listing = endpointSlices.list()
    val items = listing.getOrNull()?.items.orEmpty()
    return items.map { slice -> slice.metadata.name }
}

private suspend fun Parts.isStale(name: String): Boolean? {
    val held = endpointSlices.get(name)
    val stored = held.getOrNull()?.resource
    return stored?.run { endpoints.all { endpoint -> endpoint.conditions.stale } }
}

private suspend fun Parts.bundleVersion(): Long? {
    val held = trustBundles.get(PEER_CELL)
    val stored = held.getOrNull()?.resource
    return stored?.run { metadata.resourceVersion }
}

private suspend fun Parts.bundleSequence(): Long? {
    val held = trustBundles.get(PEER_CELL)
    val stored = held.getOrNull()?.resource
    return stored?.run { sequence }
}

class FederationControllerTest : FunSpec({
    context("the federation of the leader") {
        test("takes the trust bundle of a peer once per sequence and imports the slices it offers of its imports") {
            val federation = TestFederation.create()
            val peer = federation.cell(PEER_DOMAIN)
            val events = mutableListOf<ControlPlaneEvent>()
            withFederatedParts(federation, report = { event -> events += event }) { parts, _ ->
                parts.peerings.put(peeringOf(ttlSeconds = TTL_SECONDS))
                awaitThat { parts.peeringCache.snapshot.items.size == 1 }
                val offered = listOf(
                    sliceOf(FIRST_SLICE),
                    sliceOf(name = "payments-b", service = PAYMENTS),
                    sliceOf(name = "orders-c", cell = "cell-c"),
                    sliceOf(name = "orders-huge", instances = List(1_025) { index -> "instance-$index" }),
                )
                val peers = FakePeers(bundle = federation.bundleOf(peer, sequence = 1L), slices = offered)
                val check = checkNotNull(parts.federation)
                val clock = Ticking(Instant.fromEpochSeconds(1_800_000_000L))
                val controller = FederationController(parts = parts, peers = peers, check = check, clock = clock)
                val fence = fenceOf(parts)
                controller.tick(fence)
                parts.bundleSequence() shouldBe 1L
                val version = parts.bundleVersion()
                controller.tick(fence)
                parts.bundleVersion() shouldBe version
                parts.sliceNames() shouldBe listOf(FIRST_SLICE)
                peers.slices = listOf(sliceOf(SECOND_SLICE))
                controller.tick(fence)
                parts.sliceNames() shouldBe listOf(SECOND_SLICE)
                peers.isBroken = true
                controller.tick(fence)
                parts.sliceNames() shouldBe listOf(SECOND_SLICE)
                peers.slices = null
                controller.tick(fence)
                parts.sliceNames() shouldBe listOf(SECOND_SLICE)
            }
            val peered = events.filter { event -> event.toString().startsWith("Peer") }
            peered.map { event -> event.toString() } shouldBe listOf(
                "PeerConnected($PEER_CELL)",
                "PeerLost($PEER_CELL)",
            )
        }

        test("keeps its imports while etcd fails and ages them by the default time to live of a peering") {
            withFederatedParts(TestFederation.create()) { parts, broken ->
                parts.peerings.put(peeringOf())
                awaitThat { parts.peeringCache.snapshot.items.size == 1 }
                val peers = FakePeers(slices = listOf(sliceOf(FIRST_SLICE)))
                val clock = Ticking(Instant.fromEpochSeconds(1_800_000_000L))
                val controller = FederationController(
                    parts = parts,
                    peers = peers,
                    check = checkNotNull(parts.federation),
                    clock = clock,
                )
                val fence = fenceOf(parts)
                controller.tick(fence)
                peers.slices = null
                broken.isBroken = true
                controller.tick(fence)
                broken.isBroken = false
                clock.now += DEFAULT_TTL_SECONDS.seconds
                controller.tick(fence)
                parts.sliceNames() shouldBe emptyList()
            }
        }

        test("marks the imports of a silent peer stale after half of their time to live and removes them after it") {
            withFederatedParts(TestFederation.create()) { parts, _ ->
                parts.peerings.put(peeringOf(ttlSeconds = TTL_SECONDS))
                awaitThat { parts.peeringCache.snapshot.items.size == 1 }
                val peers = FakePeers(slices = listOf(sliceOf(FIRST_SLICE)))
                val clock = Ticking(Instant.fromEpochSeconds(1_800_000_000L))
                val controller = FederationController(
                    parts = parts,
                    peers = peers,
                    check = checkNotNull(parts.federation),
                    clock = clock,
                )
                val fence = fenceOf(parts)
                controller.tick(fence)
                peers.slices = null
                clock.now += (TTL_SECONDS / 2 - 1).seconds
                controller.tick(fence)
                parts.isStale(FIRST_SLICE) shouldBe false
                clock.now += 1.seconds
                controller.tick(fence)
                parts.isStale(FIRST_SLICE) shouldBe true
                controller.tick(fence)
                clock.now += (TTL_SECONDS / 2).seconds
                controller.tick(fence)
                parts.isStale(FIRST_SLICE).shouldBeNull()
            }
        }

        test("drops the imports and the trust bundle of a peer once its peering is deleted and keeps its own slices") {
            val federation = TestFederation.create()
            val peer = federation.cell(PEER_DOMAIN)
            withFederatedParts(federation) { parts, _ ->
                parts.peerings.put(peeringOf(ttlSeconds = TTL_SECONDS))
                awaitThat { parts.peeringCache.snapshot.items.size == 1 }
                parts.endpointSlices.put(sliceOf(name = OWN_SLICE, cell = OWN_CELL))
                val peers = FakePeers(
                    bundle = federation.bundleOf(peer, sequence = 1L),
                    slices = listOf(sliceOf(FIRST_SLICE)),
                )
                val controller = FederationController(
                    parts = parts,
                    peers = peers,
                    check = checkNotNull(parts.federation),
                    clock = Ticking(Instant.fromEpochSeconds(1_800_000_000L)),
                )
                val fence = fenceOf(parts)
                controller.tick(fence)
                parts.sliceNames() shouldBe listOf(FIRST_SLICE, OWN_SLICE)
                parts.bundleSequence() shouldBe 1L
                parts.peerings.delete(name = PEER_CELL, version = null)
                awaitThat {
                    val held = parts.peeringCache.snapshot.items
                    held.isEmpty()
                }
                controller.tick(fence)
                parts.sliceNames() shouldBe listOf(OWN_SLICE)
                parts.bundleSequence().shouldBeNull()
            }
        }

        test("forgets no peer before it knows which peerings there are") {
            val federation = TestFederation.create()
            withParts { parts, _ ->
                parts.endpointSlices.put(sliceOf(FIRST_SLICE))
                val controller = FederationController(
                    parts = parts,
                    peers = FakePeers(slices = emptyList()),
                    check = BundleCheck(
                        crypto = federation.crypto,
                        roots = listOf(federation.certificate),
                        own = TrustDomain.of(TRUST_DOMAIN),
                    ),
                    clock = Ticking(Instant.fromEpochSeconds(1_800_000_000L)),
                )
                controller.tick(fenceOf(parts))
                parts.sliceNames() shouldBe listOf(FIRST_SLICE)
            }
        }

        test("imports no more endpoints than its budget and is degraded while it leads and a peer is silent") {
            withFederatedParts(TestFederation.create()) { parts, _ ->
                parts.peerings.put(peeringOf())
                awaitThat { parts.peeringCache.snapshot.items.size == 1 }
                val peers = FakePeers(slices = listOf(sliceOf(FIRST_SLICE), sliceOf(SECOND_SLICE)))
                val clock = Ticking(Instant.fromEpochSeconds(1_800_000_000L))
                val controller = FederationController(
                    parts = parts,
                    peers = peers,
                    check = checkNotNull(parts.federation),
                    clock = clock,
                    maxImported = 1,
                )
                controller.health() shouldBe Health.Up
                val fence = fenceOf(parts)
                controller.tick(fence)
                parts.sliceNames() shouldBe listOf(FIRST_SLICE)
                controller.health() shouldBe Health.Up
                peers.slices = null
                controller.tick(fence)
                controller.health().status shouldBe HealthStatus.Degraded
                clock.now += 2.minutes
                controller.health() shouldBe Health.Up
            }
        }

        test("is only built with a federation, clients and primitives, and runs after the judge of the rollouts") {
            withFederatedParts(null) { parts, _ ->
                val clock = Ticking(Instant.fromEpochSeconds(1_800_000_000L))
                federationOf(parts = parts, clients = null, clock = clock).shouldBeNull()
                val judge = RolloutJudge(
                    rollouts = parts.rollouts,
                    rolloutCache = parts.rolloutCache,
                    instanceCache = parts.instanceCache,
                    signals = parts.signals,
                    clock = clock,
                )
                leaderWork(
                    judge = judge,
                    staged = StagedController(parts = parts, clock = clock),
                    fleets = FleetController(parts = parts, clock = clock),
                    federation = null,
                )(fenceOf(parts))
            }
            withFederatedParts(TestFederation.create()) { parts, _ ->
                val clock = Ticking(Instant.fromEpochSeconds(1_800_000_000L))
                federationOf(parts = parts, clients = null, clock = clock).shouldBeNull()
            }
        }
    }
})
