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
import com.davils.kortex.controlplane.TrustBundleRefusal
import com.davils.kortex.controlplane.fixture.awaitThat
import com.davils.kortex.controlplane.fixture.fenceOf
import com.davils.kortex.controlplane.internal.federation.fixture.FakePeers
import com.davils.kortex.controlplane.internal.federation.fixture.Federating
import com.davils.kortex.controlplane.internal.federation.fixture.PEER_CELL
import com.davils.kortex.controlplane.internal.federation.fixture.PEER_DOMAIN
import com.davils.kortex.controlplane.internal.federation.fixture.bundleOf
import com.davils.kortex.controlplane.internal.federation.fixture.importedNames
import com.davils.kortex.controlplane.internal.federation.fixture.peered
import com.davils.kortex.controlplane.internal.federation.fixture.peeringOf
import com.davils.kortex.controlplane.internal.federation.fixture.sliceOf
import com.davils.kortex.controlplane.internal.federation.fixture.storedBundle
import com.davils.kortex.controlplane.internal.federation.fixture.withFederatedParts
import com.davils.kortex.fixture.pki.TestFederation
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import kotlin.time.Clock

private const val REGION: String = "eu"
private const val REBUILT_DOMAIN: String = "cell-b-new.test"

private fun reasonsOf(events: List<ControlPlaneEvent>): List<TrustBundleRefusal> {
    val refused = events.filterIsInstance<ControlPlaneEvent.TrustBundleRefused>()
    return refused.map { event -> event.reason }
}

class TrustExchangeTest : FunSpec({
    context("the trust bundle of a peer") {
        test("follows the region of its peering although the peer offers the same sequence or nothing") {
            val federation = TestFederation.create()
            val bundle = federation.bundleOf(federation.cell(PEER_DOMAIN), sequence = 1L)
            withFederatedParts(federation) { parts, _ ->
                parts.peered(peeringOf().copy(region = REGION))
                val given = Federating(parts, FakePeers(bundle = bundle, slices = emptyList()))
                val fence = fenceOf(parts)
                given.controller.tick(fence)
                parts.storedBundle()?.region shouldBe REGION
                listOf("us" to bundle, null to null).forEach { (region, offered) ->
                    val stored = parts.peeringCache.snapshot.items
                        .getValue(PEER_CELL)
                    parts.peered(stored.copy(region = region))
                    given.peers.bundle = offered
                    given.controller.tick(fence)
                    parts.storedBundle()?.region shouldBe region
                    parts.storedBundle()?.sequence shouldBe 1L
                }
            }
        }

        test("is told as refused when the authority of the peer answered and handed none out") {
            val federation = TestFederation.create()
            val events = mutableListOf<ControlPlaneEvent>()
            withFederatedParts(federation, report = { event -> events += event }) { parts, _ ->
                parts.peered(peeringOf())
                val peers = FakePeers(bundle = null, slices = emptyList(), refusal = TrustBundleRefusal.Refused)
                val given = Federating(parts, peers)
                given.controller.tick(fenceOf(parts))
                reasonsOf(events) shouldBe listOf(TrustBundleRefusal.Refused)
            }
        }

        test("is removed once the peering names another trust domain, and taken anew from there") {
            val federation = TestFederation.create()
            val bundle = federation.bundleOf(federation.cell(PEER_DOMAIN), sequence = 2L)
            val events = mutableListOf<ControlPlaneEvent>()
            withFederatedParts(federation, report = { event -> events += event }) { parts, _ ->
                parts.peered(peeringOf())
                val given = Federating(parts, FakePeers(bundle = bundle, slices = emptyList()))
                val fence = fenceOf(parts)
                given.controller.tick(fence)
                val stored = parts.peeringCache.snapshot.items
                    .getValue(PEER_CELL)
                parts.peered(stored.copy(trustDomain = REBUILT_DOMAIN))
                given.peers.bundle = bundle.copy(trustDomain = REBUILT_DOMAIN)
                given.controller.tick(fence)
                parts.storedBundle().shouldBeNull()
                reasonsOf(events) shouldBe listOf(TrustBundleRefusal.TrustDomain)
                given.peers.bundle = federation.bundleOf(federation.cell(REBUILT_DOMAIN), sequence = 1L)
                given.controller.tick(fence)
                parts.storedBundle()?.trustDomain shouldBe REBUILT_DOMAIN
            }
        }

        test("is removed with the slices of the peer once this cell has no federation roots") {
            val federation = TestFederation.create()
            val bundle = federation.bundleOf(federation.cell(PEER_DOMAIN), sequence = 1L)
            val events = mutableListOf<ControlPlaneEvent>()
            withFederatedParts(null, report = { event -> events += event }) { parts, _ ->
                parts.trustBundles.put(bundle)
                parts.endpointSlices.put(sliceOf("orders-b-000"))
                parts.peered(peeringOf())
                val controller = FederationController(parts = parts, peers = null, clock = Clock.System)
                val fence = fenceOf(parts)
                controller.tick(fence)
                parts.storedBundle().shouldBeNull()
                parts.importedNames() shouldBe emptyList()
                awaitThat {
                    parts.bundleCache.snapshot.items
                        .isEmpty()
                }
                controller.health().status shouldBe HealthStatus.Degraded
                reasonsOf(events) shouldBe listOf(TrustBundleRefusal.MissingRoots)
                parts.trustBundles.put(bundle)
                parts.peerings.delete(name = PEER_CELL, version = null)
                awaitThat {
                    parts.peeringCache.snapshot.items
                        .isEmpty()
                }
                controller.tick(fence)
                parts.storedBundle().shouldBeNull()
                controller.health() shouldBe Health.Up
            }
        }

        test("is removed once it no longer chains to a federation root of this cell") {
            val former = TestFederation.create()
            val bundle = former.bundleOf(former.cell(PEER_DOMAIN), sequence = 1L)
            val events = mutableListOf<ControlPlaneEvent>()
            withFederatedParts(TestFederation.create(), report = { event -> events += event }) { parts, _ ->
                parts.trustBundles.put(bundle)
                parts.peered(peeringOf())
                val given = Federating(parts, FakePeers(bundle = bundle, slices = emptyList()))
                given.controller.tick(fenceOf(parts))
                parts.storedBundle().shouldBeNull()
                reasonsOf(events) shouldBe listOf(TrustBundleRefusal.Chain)
            }
        }

        test("is told with its reason once per change, and degrades the federation until it is taken") {
            val federation = TestFederation.create()
            val peer = federation.cell(PEER_DOMAIN)
            val events = mutableListOf<ControlPlaneEvent>()
            withFederatedParts(federation, report = { event -> events += event }) { parts, _ ->
                parts.peered(peeringOf())
                val given = Federating(parts, FakePeers(bundle = null, slices = emptyList()))
                val fence = fenceOf(parts)
                given.controller.tick(fence)
                given.controller.tick(fence)
                reasonsOf(events) shouldBe listOf(TrustBundleRefusal.Unreachable)
                given.controller.health().status shouldBe HealthStatus.Degraded
                val current = federation.bundleOf(peer, sequence = 2L)
                given.peers.bundle = current
                given.controller.tick(fence)
                awaitThat {
                    parts.bundleCache.snapshot.items
                        .isNotEmpty()
                }
                given.controller.health() shouldBe Health.Up
                given.peers.bundle = null
                given.controller.tick(fence)
                given.controller.health() shouldBe Health.Up
                val outdated = federation.bundleOf(federation.cell(PEER_DOMAIN), sequence = 1L)
                val unreadable = current.copy(certificates = listOf("unreadable"), sequence = 3L)
                listOf(outdated, unreadable).forEach { bundle ->
                    given.peers.bundle = bundle
                    given.controller.tick(fence)
                    given.controller.health().status shouldBe HealthStatus.Degraded
                    parts.storedBundle()?.sequence shouldBe 2L
                }
                reasonsOf(events) shouldBe listOf(
                    TrustBundleRefusal.Unreachable,
                    TrustBundleRefusal.Unreachable,
                    TrustBundleRefusal.Outdated,
                    TrustBundleRefusal.Unreadable,
                )
            }
        }

        test("is told as work that failed while etcd refuses to write or to remove it, and follows later") {
            val federation = TestFederation.create()
            val bundle = federation.bundleOf(federation.cell(PEER_DOMAIN), sequence = 1L)
            val events = mutableListOf<ControlPlaneEvent>()
            withFederatedParts(federation, report = { event -> events += event }) { parts, broken ->
                parts.peered(peeringOf())
                val given = Federating(parts, FakePeers(bundle = bundle, slices = emptyList()))
                val fence = fenceOf(parts)
                val failures = { events.filterIsInstance<ControlPlaneEvent.LeaderWorkFailed>().size }
                broken.failing = setOf("txn")
                given.controller.tick(fence)
                failures() shouldBe 1
                parts.storedBundle().shouldBeNull()
                broken.failing = emptySet()
                given.controller.tick(fence)
                parts.storedBundle()?.sequence shouldBe 1L
                val stored = parts.peeringCache.snapshot.items
                    .getValue(PEER_CELL)
                parts.peered(stored.copy(trustDomain = REBUILT_DOMAIN))
                broken.failing = setOf("txn")
                given.controller.tick(fence)
                failures() shouldBe 2
                parts.storedBundle()?.sequence shouldBe 1L
                broken.failing = emptySet()
                given.peers.bundle = null
                given.controller.tick(fence)
                parts.storedBundle().shouldBeNull()
            }
        }

        test("is refused as outdated when it changes its certificates under the same sequence") {
            val federation = TestFederation.create()
            val events = mutableListOf<ControlPlaneEvent>()
            withFederatedParts(federation, report = { event -> events += event }) { parts, _ ->
                parts.peered(peeringOf())
                val taken = federation.bundleOf(federation.cell(PEER_DOMAIN), sequence = 1L)
                val given = Federating(parts, FakePeers(bundle = taken, slices = emptyList()))
                val fence = fenceOf(parts)
                given.controller.tick(fence)
                given.peers.bundle = federation.bundleOf(federation.cell(PEER_DOMAIN), sequence = 1L)
                given.controller.tick(fence)
                parts.storedBundle()?.certificates shouldBe taken.certificates
                reasonsOf(events) shouldBe listOf(TrustBundleRefusal.Outdated)
            }
        }

        test("is told missing without clients") {
            val events = mutableListOf<ControlPlaneEvent>()
            withFederatedParts(TestFederation.create(), report = { event -> events += event }) { parts, _ ->
                parts.peered(peeringOf())
                val controller = FederationController(parts = parts, peers = null, clock = Clock.System)
                controller.tick(fenceOf(parts))
                reasonsOf(events) shouldBe listOf(TrustBundleRefusal.MissingClients)
                controller.health().status shouldBe HealthStatus.Degraded
            }
        }
    }
})
