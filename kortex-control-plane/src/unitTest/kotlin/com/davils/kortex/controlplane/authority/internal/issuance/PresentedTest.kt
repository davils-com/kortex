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

package com.davils.kortex.controlplane.authority.internal.issuance

import com.davils.kortex.controlplane.authority.fixture.authorityWith
import com.davils.kortex.controlplane.authority.fixture.issuerWith
import com.davils.kortex.controlplane.authority.fixture.request
import com.davils.kortex.controlplane.authority.fixture.rootOf
import com.davils.kortex.controlplane.authority.fixture.value
import com.davils.kortex.controlplane.authority.internal.state.Unrecorded
import com.davils.kortex.controlplane.fixture.ORDERS
import com.davils.kortex.controlplane.fixture.TRUST_DOMAIN
import com.davils.krypt.spiffe.TrustDomain
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class PresentedTest : FunSpec({
    context("a certificate a caller presents") {
        test("counts as issued here only when it is no authority and carries the signature of this one") {
            val root = rootOf()
            val namesake = rootOf()
            val stranger = rootOf(name = "another-authority")
            val authority = root.authorityWith(Unrecorded)
            val presented = Presented(authority = authority, repository = Unrecorded)
            val subject = TrustDomain.of(TRUST_DOMAIN).idOf("service", ORDERS)
            val verdicts = listOf(root, namesake, stranger).map { issuing ->
                val issuer = issuing.issuerWith(issuing.authorityWith(Unrecorded))
                val chain = issuer.issue(request = issuing.request(), subject = subject).value()
                presented.isIssuedHere(chain.first())
            }
            verdicts shouldBe listOf(true, false, false)
            presented.isIssuedHere(root.certificate) shouldBe false
        }
    }
})
