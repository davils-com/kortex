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

package com.davils.kortex.addon.authguard.internal.permission

import com.davils.kortex.addon.authguard.Assurance
import com.davils.kortex.addon.authguard.api.model.AgentsCondition
import com.davils.kortex.addon.authguard.fixture.Policies
import com.davils.kortex.addon.authguard.fixture.Tokens
import com.davils.kortex.addon.authguard.permission.Attribute
import com.davils.kortex.addon.authguard.permission.DecisionReason
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import java.math.BigDecimal
import kotlin.time.Instant

private const val AMOUNT: String = "amount"
private const val CURRENCY: String = "currency"
private const val URGENT: String = "isUrgent"
private const val BERLIN: String = "Europe/Berlin"
private const val TIME: String = "time"
private const val ASSURANCE: String = "assurance"
private const val NETWORK: String = "network"

private fun amount(text: String): Question =
    Policies.question(attributes = mapOf(AMOUNT to Attribute.Number(BigDecimal(text))))

private fun number(least: String? = null, most: String? = null, values: List<String>? = null): AgentsCondition =
    AgentsCondition(kind = "number", name = AMOUNT, values = values, least = least, most = most)

private fun text(name: String, values: List<String>?): AgentsCondition =
    AgentsCondition(kind = "text", name = name, values = values)

private fun flag(name: String, values: List<String>): AgentsCondition =
    AgentsCondition(kind = "flag", name = name, values = values)

private suspend fun isMet(condition: AgentsCondition, question: Question): Boolean =
    Policies.reason(condition, question) == DecisionReason.Granted

private suspend fun isMetAt(condition: AgentsCondition, at: String): Boolean =
    isMet(condition, Policies.question(at = Instant.parse(at)))

class ConditionsTest : FunSpec({
    context("a value of the call") {
        test("is compared as a number, with its limits included") {
            isMet(number(most = "500"), amount("500.00")) shouldBe true
            isMet(number(most = "500"), amount("500.01")) shouldBe false
            isMet(number(least = "10", most = "500"), amount("9.99")) shouldBe false
            isMet(number(values = listOf("5", "7")), amount("7.0")) shouldBe true
            isMet(number(values = listOf("5", "7")), amount("6")) shouldBe false
            isMet(number(), amount("6")) shouldBe true
            isMet(number(least = "5"), amount("6")) shouldBe true
        }

        test("allows nothing when it is missing, of another kind, or the rule is not readable") {
            isMet(number(most = "500"), Policies.question()) shouldBe false
            isMet(number(most = "five"), amount("1")) shouldBe false
            isMet(number(least = "five"), amount("1")) shouldBe false
            isMet(number(values = listOf("five", "1")), amount("1")) shouldBe false
            val text = Policies.question(attributes = mapOf(AMOUNT to Attribute.Text("1")))
            isMet(number(most = "500"), text) shouldBe false
            Policies.denial(number(least = "five"), amount("1")) shouldBe DecisionReason.Denied
        }

        test("is compared as a text letter by letter, and as a flag") {
            val told = Policies.question(
                attributes = mapOf(CURRENCY to Attribute.Text("007"), URGENT to Attribute.Flag(true)),
            )
            isMet(text(CURRENCY, listOf("EUR", "007")), told) shouldBe true
            isMet(text(CURRENCY, listOf("7")), told) shouldBe false
            isMet(text(CURRENCY, null), told) shouldBe false
            isMet(text("colour", listOf("7")), told) shouldBe false
            isMet(flag(URGENT, listOf("true")), told) shouldBe true
            isMet(flag(URGENT, listOf("false")), told) shouldBe false
            isMet(flag(CURRENCY, listOf("true")), told) shouldBe false
            isMet(AgentsCondition(kind = "flag", name = URGENT), told) shouldBe false
        }
    }

    context("the owner") {
        test("is the caller, and a resource without one belongs to nobody") {
            val own = AgentsCondition(kind = "owner")
            isMet(own, Policies.question(Policies.account(owner = "ada"))) shouldBe true
            isMet(own, Policies.question(Policies.account(owner = "bob"))) shouldBe false
            isMet(own, Policies.question(Policies.account())) shouldBe false
            isMet(own, Policies.question()) shouldBe false
            isMet(own.copy(values = listOf("ada")), Policies.question(Policies.account(owner = "ada"))) shouldBe false
        }
    }

    context("a time") {
        test("counts in its zone, from the begin to before the end") {
            val days = listOf("monday", "friday")
            val work = AgentsCondition(kind = TIME, name = BERLIN, values = days, least = "08:00", most = "18:00")
            isMetAt(work, "2027-01-04T07:00:00Z") shouldBe true
            isMetAt(work, "2027-01-04T06:59:59Z") shouldBe false
            isMetAt(work, "2027-01-04T17:00:00Z") shouldBe false
            isMetAt(work, "2027-01-05T10:00:00Z") shouldBe false
        }

        test("is open at the side that is not told") {
            val late = AgentsCondition(kind = TIME, name = "UTC", least = "20:00")
            isMetAt(late, "2027-01-04T21:00:00Z") shouldBe true
            isMetAt(late, "2027-01-04T19:00:00Z") shouldBe false
            val early = AgentsCondition(kind = TIME, name = "UTC", most = "06:00")
            isMetAt(early, "2027-01-04T05:00:00Z") shouldBe true
            isMetAt(early, "2027-01-04T06:00:00Z") shouldBe false
        }

        test("may pass midnight, and the morning belongs to the evening before") {
            val night = AgentsCondition(
                kind = TIME,
                name = "UTC",
                values = listOf("monday"),
                least = "22:00",
                most = "06:00",
            )
            isMetAt(night, "2027-01-04T23:00:00Z") shouldBe true
            isMetAt(night, "2027-01-05T05:59:00Z") shouldBe true
            isMetAt(night, "2027-01-04T05:59:00Z") shouldBe false
            isMetAt(night, "2027-01-04T12:00:00Z") shouldBe false
        }

        test("allows nothing when it is not readable") {
            val broken = listOf(
                AgentsCondition(kind = TIME),
                AgentsCondition(kind = TIME, name = "Mars/Base"),
                AgentsCondition(kind = TIME, name = BERLIN, values = listOf("someday")),
                AgentsCondition(kind = TIME, name = BERLIN, least = "8"),
            )
            broken.forEach { condition -> isMetAt(condition, "2027-01-04T10:00:00Z") shouldBe false }
        }
    }

    context("the network") {
        test("is the one the call came from") {
            val office = AgentsCondition(kind = NETWORK, values = listOf("192.168.0.0/16", "10.1.0.0/16"))
            isMet(office, Policies.question()) shouldBe true
            isMet(office, Policies.question(address = "10.2.0.1")) shouldBe false
            isMet(office, Policies.question(address = "none")) shouldBe false
            val broken = AgentsCondition(kind = NETWORK, values = listOf("ten", "10.0.0.0/8"))
            isMet(broken, Policies.question()) shouldBe false
            isMet(AgentsCondition(kind = NETWORK), Policies.question()) shouldBe false
        }
    }

    context("the login") {
        test("has to be strong and fresh enough") {
            val strong = AgentsCondition(kind = ASSURANCE, least = "Multiple")
            isMet(strong, Policies.question(assurance = Assurance.Multiple)) shouldBe true
            isMet(strong, Policies.question(assurance = Assurance.PhishingResistant)) shouldBe true
            isMet(strong, Policies.question()) shouldBe false
            isMet(strong, Policies.question(assurance = null)) shouldBe false
            isMet(AgentsCondition(kind = ASSURANCE, least = "Some"), Policies.question()) shouldBe false
            isMet(AgentsCondition(kind = ASSURANCE, most = "600"), Policies.question()) shouldBe true
            isMet(AgentsCondition(kind = ASSURANCE, most = "599"), Policies.question()) shouldBe false
            isMet(AgentsCondition(kind = ASSURANCE, most = "soon"), Policies.question()) shouldBe false
            val service = Policies.question(assurance = null, authenticatedAt = null, at = Tokens.start)
            isMet(AgentsCondition(kind = ASSURANCE, most = "600"), service) shouldBe false
        }
    }
})
