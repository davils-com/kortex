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

import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.controlplane.TrustBundleRefusal
import com.davils.kortex.controlplane.fixture.TRUST_DOMAIN
import com.davils.kortex.controlplane.internal.federation.fixture.PEER_CELL
import com.davils.kortex.controlplane.internal.federation.fixture.PEER_DOMAIN
import com.davils.kortex.controlplane.internal.federation.fixture.bundleOf
import com.davils.kortex.fixture.pki.TestFederation
import com.davils.kortex.fixture.pki.UnusableAuthority
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMetadata
import com.davils.kortex.network.api.controlplane.model.ControlPlaneTrustBundle
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.spiffe.TrustDomain
import com.davils.krypt.x509.Certificates
import com.davils.krypt.x509.name.GeneralName
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.choice
import io.kotest.property.arbitrary.constant
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.long
import io.kotest.property.arbitrary.map
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll

private const val TAKEN_CERTIFICATES: Int = 8
private const val OTHER_DOMAIN: String = "cell-c.test"
private const val MOST_TEXT: Int = 400
private const val BEGIN: String = "-----BEGIN CERTIFICATE-----"
private const val END: String = "-----END CERTIFICATE-----"
private const val MOST_CERTIFICATES: Int = 3
private const val MOST_DOMAIN: Int = 40

private fun checkOf(federation: TestFederation, isRooted: Boolean = true): BundleCheck = BundleCheck(
    crypto = federation.crypto,
    roots = listOfNotNull(federation.certificate.takeIf { isRooted }),
    own = TrustDomain.of(TRUST_DOMAIN),
)

class BundleCheckTest : FunSpec({
    context("a trust bundle of another cell") {
        test("is accepted when the root signed its intermediate for its trust domain alone and its sequence grows") {
            val federation = TestFederation.create()
            val peer = federation.cell(PEER_DOMAIN)
            val check = checkOf(federation)
            val first = federation.bundleOf(peer, sequence = 1L)
            check.isAccepted(bundle = first, stored = null) shouldBe true
            check.isAccepted(bundle = federation.bundleOf(peer, sequence = 2L), stored = first) shouldBe true
            check.isAccepted(bundle = first, stored = first) shouldBe false
        }

        test("is refused when its authority has a key that anchors nothing") {
            val crypto = Crypto()
            val decoded = Certificates(crypto).decodePem(UnusableAuthority.root)
            val roots = checkNotNull(decoded.getOrNull())
            val check = BundleCheck(crypto = crypto, roots = roots, own = TrustDomain.of(TRUST_DOMAIN))
            val bundle = ControlPlaneTrustBundle(
                metadata = ControlPlaneMetadata(name = PEER_CELL),
                cell = PEER_CELL,
                trustDomain = UnusableAuthority.TRUST_DOMAIN,
                certificates = listOf(UnusableAuthority.brainpool),
                sequence = 1L,
            )
            checkNotNull(check.authoritiesOf(bundle)).size shouldBe 1
            check.refusalOf(bundle) shouldBe TrustBundleRefusal.Unreadable
        }

        test("is refused for the own trust domain, a changed trust domain or a cell without a federation") {
            val federation = TestFederation.create()
            val own = federation.cell(TRUST_DOMAIN)
            val peer = federation.cell(PEER_DOMAIN)
            val other = federation.cell(OTHER_DOMAIN)
            val check = checkOf(federation)
            check.isAccepted(bundle = federation.bundleOf(own, sequence = 1L), stored = null) shouldBe false
            val stored = federation.bundleOf(peer, sequence = 1L)
            check.isAccepted(bundle = federation.bundleOf(other, sequence = 2L), stored = stored) shouldBe false
            checkOf(federation, isRooted = false).isAccepted(bundle = stored, stored = null) shouldBe false
        }

        test("is refused when its intermediate may sign below it, for other names or under another root") {
            val federation = TestFederation.create()
            val check = checkOf(federation)
            val deep = federation.cell(
                trustDomain = PEER_DOMAIN,
                permitted = listOf(GeneralName.Uri(PEER_DOMAIN)),
                pathLength = 1,
            )
            val wide = federation.cell(
                trustDomain = PEER_DOMAIN,
                permitted = listOf(GeneralName.Uri(OTHER_DOMAIN)),
                pathLength = 0,
            )
            val stranger = TestFederation.create()
            val foreign = stranger.cell(PEER_DOMAIN)
            check.isAccepted(bundle = federation.bundleOf(deep, sequence = 1L), stored = null) shouldBe false
            check.isAccepted(bundle = federation.bundleOf(wide, sequence = 1L), stored = null) shouldBe false
            check.isAccepted(bundle = stranger.bundleOf(foreign, sequence = 1L), stored = null) shouldBe false
        }

        test("is refused when one of its certificates cannot be read or it names none") {
            val federation = TestFederation.create()
            val peer = federation.cell(PEER_DOMAIN)
            val check = checkOf(federation)
            val bundle = federation.bundleOf(peer, sequence = 1L)
            val unreadable = bundle.copy(certificates = bundle.certificates + "unreadable")
            check.isAccepted(bundle = unreadable, stored = null) shouldBe false
            check.isAccepted(bundle = bundle.copy(certificates = emptyList()), stored = null) shouldBe false
            val crowded = List(size = TAKEN_CERTIFICATES + 1) { bundle.certificates.single() }
            check.isAccepted(bundle = bundle.copy(certificates = crowded.drop(1)), stored = null) shouldBe true
            check.isAccepted(bundle = bundle.copy(certificates = crowded), stored = null) shouldBe false
            check.authoritiesOf(bundle)?.size shouldBe 1
        }
    }

    context("a trust bundle a peer made up") {
        test("is refused for any text, any trust domain and any change of a valid certificate, and never fails") {
            val federation = TestFederation.create()
            val peer = federation.cell(PEER_DOMAIN)
            val check = checkOf(federation)
            val valid = federation.bundleOf(peer, sequence = 1L)
            val pem = valid.certificates.single()
            val lines = pem.lines().filterNot { line -> line.startsWith("-----") }
            val body = lines.joinToString(separator = "")
            val wrapped = Arb.string(0..MOST_TEXT).map { found -> "$BEGIN\n$found\n$END" }
            val changed = Arb.int(body.indices).map { index ->
                pem.replaceFirst(oldValue = body, newValue = flipped(body, index))
            }
            val texts = Arb.choice(
                Arb.string(0..MOST_TEXT),
                wrapped,
                changed,
                Arb.constant(pem + pem),
            )
            checkAll(
                Arb.list(texts, 0..MOST_CERTIFICATES),
                Arb.string(0..MOST_DOMAIN),
                Arb.long(),
            ) { certificates, trustDomain, sequence ->
                val made = valid.copy(certificates = certificates, trustDomain = trustDomain, sequence = sequence)
                val isAccepted = check.isAccepted(bundle = made, stored = null)
                val isOriginal = certificates == valid.certificates && trustDomain == valid.trustDomain
                (!isAccepted || isOriginal).shouldBeTrue()
            }
        }
    }
})

private fun flipped(text: String, index: Int): String {
    val current = text[index]
    val replacement = 'A'.takeIf { current != 'A' } ?: 'B'
    return text.replaceRange(startIndex = index, endIndex = index + 1, replacement = replacement.toString())
}
