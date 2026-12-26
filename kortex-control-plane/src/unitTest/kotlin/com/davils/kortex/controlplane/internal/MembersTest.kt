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

package com.davils.kortex.controlplane.internal

import com.davils.krypt.spiffe.TrustDomain
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private const val OPERATOR: String = "spiffe://prod.example/service/operator"
private const val PARTNER: String = "spiffe://partner.example/service/operator"

class MembersTest : FunSpec({
    context("the names of operators") {
        test("must be SPIFFE ids of the trust domain, or of any while the trust domain is not known") {
            val domain = TrustDomain.of("prod.example")
            areMembers(ids = emptyList(), domain = domain) shouldBe true
            areMembers(ids = listOf(OPERATOR), domain = domain) shouldBe true
            areMembers(ids = listOf(OPERATOR, PARTNER), domain = domain) shouldBe false
            areMembers(ids = listOf(OPERATOR, PARTNER), domain = null) shouldBe true
            areMembers(ids = listOf("operator"), domain = null) shouldBe false
        }
    }
})
