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

import com.davils.kore.core.principal.principal
import com.davils.kortex.agent.fixture.policyOf
import com.davils.krypt.spiffe.TrustDomain
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private const val DOMAIN: String = "kortex.test"
private const val PAYMENTS: String = "payments"
private const val ORDERS: String = "orders"

private fun idOf(service: String, domain: String = DOMAIN): String = "spiffe://$domain/service/$service"

class AccessTest : FunSpec({
    context("the access to a service") {
        test("is granted to its own instances and to the sources of its policies without operations") {
            val access = Access(service = PAYMENTS, trustDomain = TrustDomain.of(DOMAIN))
            access.allows(principal(idOf(PAYMENTS))) shouldBe true
            access.allows(principal(idOf(ORDERS))) shouldBe false
            val policies = listOf(
                policyOf(target = PAYMENTS, source = ORDERS),
                policyOf(target = "billing", source = "shipping"),
                policyOf(target = PAYMENTS, source = "audit", operations = listOf("refund")),
                policyOf(target = PAYMENTS, source = "ledger", operations = emptyList()),
            )
            access.update(policies.associateBy { policy -> policy.metadata.name })
            access.allows(principal(idOf(ORDERS))) shouldBe true
            access.allows(principal(idOf("ledger"))) shouldBe true
            access.allows(principal(idOf("shipping"))) shouldBe false
            access.allows(principal(idOf("audit"))) shouldBe false
            access.allows(principal(idOf(ORDERS, domain = "other.test"))) shouldBe false
            access.allows(principal("spiffe://$DOMAIN/node/orders")) shouldBe false
            access.allows(principal("spiffe://$DOMAIN/service/orders/extra")) shouldBe false
            access.allows(principal("ipc:orders")) shouldBe false
        }
    }
})
