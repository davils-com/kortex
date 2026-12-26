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

package com.davils.kortex.testing

import com.davils.kortex.addon.authguard.Assurance
import com.davils.kortex.addon.authguard.api.model.AgentsCondition
import com.davils.kortex.testing.fixture.Till
import io.kotest.assertions.nondeterministic.eventually
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val USER: String = "ada"
private const val CUSTOMER: String = "customer"
private const val PAID: Int = 204
private const val UNKNOWN: Int = 401
private const val DENIED: Int = 403
private val patience = 20.seconds

private suspend fun Till.token(): String = issuer.token(user = USER, audience = Till.AGENT)

private suspend fun Till.eventuallyAnswers(token: String, status: Int) {
    eventually(patience) { pay(token) shouldBe status }
}

class TestIssuerTest : FunSpec({
    context("an agent under test") {
        test("lets a user do what a role allows, until the role is taken") {
            Till.open { till ->
                val token = till.token()
                till.eventuallyAnswers(token, DENIED)
                till.issuer.role(CUSTOMER, setOf(Till.PAY))
                till.issuer.give(user = USER, role = CUSTOMER)
                till.eventuallyAnswers(token, PAID)
                till.last shouldBe Assurance.Multiple
                till.issuer.take(user = USER, role = CUSTOMER)
                till.eventuallyAnswers(token, DENIED)
            }
        }

        test("keeps to the conditions of a role") {
            Till.open { till ->
                val small = AgentsCondition(kind = "number", name = Till.AMOUNT, most = "99")
                val large = AgentsCondition(kind = "number", name = Till.AMOUNT, most = "100")
                till.issuer.give(user = USER, role = CUSTOMER)
                till.issuer.role(CUSTOMER, setOf("payment.*"), listOf(small))
                val token = till.token()
                till.eventuallyAnswers(token, DENIED)
                till.issuer.role(CUSTOMER, setOf("payment.*"), listOf(large))
                till.eventuallyAnswers(token, PAID)
            }
        }

        test("refuses a token that expired, one for another agent and one of an ended session") {
            Till.open { till ->
                till.issuer.role(CUSTOMER, setOf("*"))
                till.issuer.give(user = USER, role = CUSTOMER)
                val former = till.token()
                till.eventuallyAnswers(former, PAID)
                val expired = till.issuer.token(user = USER, audience = Till.AGENT, lifetime = (-5).minutes)
                till.pay(expired) shouldBe UNKNOWN
                till.pay(till.issuer.token(user = USER, audience = "ledger")) shouldBe UNKNOWN
                till.issuer.signOut(USER)
                till.eventuallyAnswers(former, UNKNOWN)
                till.pay(till.token()) shouldBe PAID
            }
        }

        test("goes on with what it knows while the issuer is unavailable") {
            Till.open { till ->
                till.issuer.role(CUSTOMER, setOf(Till.PAY))
                till.issuer.give(user = USER, role = CUSTOMER)
                till.eventuallyAnswers(till.token(), PAID)
                till.issuer.isUnavailable = true
                till.pay(till.token()) shouldBe PAID
                till.issuer.isUnavailable shouldBe true
            }
        }
    }
})
