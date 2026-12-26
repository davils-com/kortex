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

package com.davils.kortex.agent.internal

import com.davils.kortex.fixture.pki.TestFederation
import com.davils.kortex.fixture.pki.UnusableAuthority
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMetadata
import com.davils.kortex.network.api.controlplane.model.ControlPlaneTrustBundle
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.spiffe.TrustDomain
import com.davils.krypt.x509.Certificates
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private const val PEER_CELL: String = "cell-b"
private const val REGION: String = "eu"
private const val PEER_DOMAIN: String = "cell-b.test"

private fun bundleOf(trustDomain: String, certificates: List<String>): ControlPlaneTrustBundle =
    ControlPlaneTrustBundle(
        metadata = ControlPlaneMetadata(name = PEER_CELL),
        cell = PEER_CELL,
        trustDomain = trustDomain,
        certificates = certificates,
        sequence = 1L,
    )

class FederationTest : FunSpec({
    context("the trust bundles of other cells") {
        test("become the anchors and the cells of their trust domains, leaving out what cannot be read") {
            val federation = TestFederation.create()
            val peer = federation.cell(PEER_DOMAIN)
            val pem = Certificates(federation.crypto).encodePem(peer.certificate)
            val bundles = listOf(
                bundleOf(PEER_DOMAIN, listOf(pem)),
                bundleOf("not a domain!", listOf(pem)),
                bundleOf("cell-c.test", listOf(pem, "unreadable")),
            )
            val domain = TrustDomain.of(PEER_DOMAIN)
            peersOf(federation.crypto, bundles) shouldBe mapOf(domain to listOf(peer.certificate))
            cellsOf(bundles) shouldBe mapOf(domain to PEER_CELL, TrustDomain.of("cell-c.test") to PEER_CELL)
        }

        test("leave out one whose authority has a key that anchors nothing") {
            val unusable = bundleOf(PEER_DOMAIN, listOf(UnusableAuthority.brainpool))
            peersOf(Crypto(), listOf(unusable)) shouldBe emptyMap()
        }

        test("gather the cells of every region, leaving out a cell without one") {
            val bundle = bundleOf(PEER_DOMAIN, emptyList())
            val bundles = listOf(
                bundle.copy(region = REGION),
                bundle.copy(cell = "cell-c", region = REGION),
                bundle.copy(cell = "cell-d", region = "us"),
                bundle.copy(cell = "cell-e"),
            )
            regionsOf(bundles) shouldBe mapOf(REGION to setOf(PEER_CELL, "cell-c"), "us" to setOf("cell-d"))
        }
    }
})
