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

import com.davils.kortex.addon.authguard.api.model.AgentsCondition
import com.davils.kortex.addon.authguard.api.model.AgentsRoleGrant
import com.davils.kortex.addon.authguard.fixture.Policies
import com.davils.kortex.addon.authguard.fixture.Tokens
import com.davils.kortex.addon.authguard.permission.DecisionReason
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds

private const val TELLER: String = Policies.TELLER
private const val CLERK: String = "clerk"
private const val KIEL: String = "kiel"
private val open = Policies.role(allow = listOf(Policies.rule()))

class EvaluatorTest : FunSpec({
    context("a role") {
        test("allows what it names, exactly, by the beginning or all of it") {
            val covering = listOf("payment.refund", "payment.*", "*")
            covering.forEach { name ->
                val role = Policies.role(allow = listOf(Policies.rule(permission = name)))
                Policies.decide(Policies.policy(role)).reason shouldBe DecisionReason.Granted
            }
            listOf("payment", "payment.refund.*", "pay.*", "payment.refun").forEach { name ->
                val role = Policies.role(allow = listOf(Policies.rule(permission = name)))
                Policies.decide(Policies.policy(role)).reason shouldBe DecisionReason.NotGranted
            }
        }

        test("allows nothing to whoever does not have it, or not now") {
            val policy = Policies.policy(open)
            Policies.decide(policy, grants = emptyList()).reason shouldBe DecisionReason.NotGranted
            Policies.decide(policy, grants = listOf(AgentsRoleGrant("ghost"))).reason shouldBe DecisionReason.NotGranted
            val later = AgentsRoleGrant(role = TELLER, begin = Tokens.start + 1.seconds)
            val former = AgentsRoleGrant(role = TELLER, end = Tokens.start)
            val current = AgentsRoleGrant(role = TELLER, begin = Tokens.start, end = Tokens.start + 1.seconds)
            Policies.decide(policy, grants = listOf(later, former)).reason shouldBe DecisionReason.NotGranted
            Policies.decide(policy, grants = listOf(current)).reason shouldBe DecisionReason.Granted
        }

        test("has what the roles it includes have, however deep, and survives a circle") {
            val first = Policies.role(name = TELLER, includes = listOf(CLERK))
            val second = Policies.role(name = CLERK, includes = listOf("basis"))
            val circle = listOf(TELLER, "ghost")
            val third = Policies.role(name = "basis", includes = circle, allow = listOf(Policies.rule()))
            Policies.decide(Policies.policy(first, second, third)).reason shouldBe DecisionReason.Granted
        }
    }

    context("a role that asks for a strong or recent login") {
        val strong = AgentsCondition(kind = "assurance", least = "Multiple")
        val recent = AgentsCondition(kind = "assurance", most = "300")
        val small = AgentsCondition(kind = "number", name = "amount", most = "100")

        test("tells that signing in again would help, if nothing else is missing") {
            listOf(strong, recent).forEach { condition ->
                Policies.reason(condition, Policies.question()) shouldBe DecisionReason.Unproven
            }
            val both = Policies.role(allow = listOf(Policies.rule(strong, small)))
            Policies.decide(Policies.policy(both)).reason shouldBe DecisionReason.Unmet
            val early = Policies.question(isEarly = true)
            Policies.decide(Policies.policy(both), early).reason shouldBe DecisionReason.Unproven
        }

        test("does not ask a service to sign in, and nobody for what is forbidden") {
            val service = Policies.question(assurance = null, authenticatedAt = null)
            Policies.reason(strong, service) shouldBe DecisionReason.Unmet
            val strict = Policies.role(allow = listOf(Policies.rule(strong)), deny = listOf(Policies.rule()))
            Policies.decide(Policies.policy(strict)).reason shouldBe DecisionReason.Denied
        }
    }

    context("a rule that forbids") {
        test("beats every rule that allows, wherever it comes from") {
            val strict = Policies.role(name = CLERK, deny = listOf(Policies.rule(permission = "payment.*")))
            val grants = Policies.held + AgentsRoleGrant(CLERK)
            val decision = Policies.decide(Policies.policy(open, strict), grants = grants)
            decision.reason shouldBe DecisionReason.Denied
            decision.isAllowed shouldBe false
            decision.steps.map { step -> step.isDeny } shouldBe listOf(false, true)
            "$decision" shouldContain CLERK
        }

        test("counts when what it asks for is not known") {
            val limit = AgentsCondition(kind = "number", name = "amount", least = "500")
            Policies.denial(limit, Policies.question()) shouldBe DecisionReason.Denied
            Policies.denial(AgentsCondition(kind = "moon"), Policies.question()) shouldBe DecisionReason.Denied
            val strange = Policies.role(deny = listOf(Policies.rule(limit)))
            "${Policies.decide(Policies.policy(strange))}" shouldContain "isMet=unknown, unmet=[number]"
        }

        test("counts for a resource whose unit is missing or unknown") {
            val strict = Policies.role(name = CLERK, deny = listOf(Policies.rule()))
            val grants = Policies.held + AgentsRoleGrant(role = CLERK, unit = KIEL)
            val policy = Policies.policy(open, strict)
            listOf(null, "atlantis", KIEL).forEach { unit ->
                val question = Policies.question(Policies.account(unit))
                Policies.decide(policy, question, grants).reason shouldBe DecisionReason.Denied
            }
            val elsewhere = Policies.question(Policies.account("south"))
            Policies.decide(policy, elsewhere, grants).reason shouldBe DecisionReason.Granted
        }
    }

    context("a role that is limited") {
        test("to a unit covers the resources of the unit and below it") {
            val grants = listOf(AgentsRoleGrant(role = TELLER, unit = "north"))
            val expected = mapOf(
                "north" to DecisionReason.Granted,
                KIEL to DecisionReason.Granted,
                "bank" to DecisionReason.Unmet,
                "south" to DecisionReason.Unmet,
                "atlantis" to DecisionReason.Unmet,
                null to DecisionReason.Unmet,
            )
            expected.forEach { (unit, reason) ->
                val question = Policies.question(Policies.account(unit))
                Policies.decide(Policies.policy(open), question, grants).reason shouldBe reason
            }
        }

        test("to a type or one resource covers nothing else") {
            val question = Policies.question(Policies.account())
            val expected = mapOf(
                AgentsRoleGrant(role = TELLER, type = Policies.ACCOUNT) to DecisionReason.Granted,
                AgentsRoleGrant(role = TELLER, type = Policies.ACCOUNT, resource = "a-1") to DecisionReason.Granted,
                AgentsRoleGrant(role = TELLER, type = Policies.ACCOUNT, resource = "a-2") to DecisionReason.Unmet,
                AgentsRoleGrant(role = TELLER, type = "card") to DecisionReason.Unmet,
                AgentsRoleGrant(role = TELLER, resource = "a-1") to DecisionReason.Unmet,
            )
            expected.forEach { (grant, reason) ->
                Policies.decide(Policies.policy(open), question, listOf(grant)).reason shouldBe reason
            }
        }

        test("does not count for a permission about the whole tenant") {
            val grants = listOf(AgentsRoleGrant(role = TELLER, unit = "bank"))
            Policies.decide(Policies.policy(open), grants = grants).reason shouldBe DecisionReason.Unmet
        }

        test("lets the caller in to an operation that checks the resource itself, unless it is forbidden for sure") {
            val question = Policies.question(isTyped = true, isEarly = true)
            val grants = listOf(AgentsRoleGrant(role = TELLER, unit = KIEL))
            Policies.decide(Policies.policy(open), question, grants).reason shouldBe DecisionReason.Granted
            val strict = Policies.role(allow = listOf(Policies.rule()), deny = listOf(Policies.rule()))
            Policies.decide(Policies.policy(strict), question).reason shouldBe DecisionReason.Denied
            Policies.decide(Policies.policy(open), question, emptyList()).reason shouldBe DecisionReason.NotGranted
        }
    }

    context("a tenant that tries its policy out") {
        test("lets pass what no role allows, but not what one forbids, and only until the date") {
            val end = Tokens.start + 1.hours
            val decision = Policies.decide(Policies.policy(probingUntil = end))
            decision.isAllowed shouldBe true
            decision.isProbed shouldBe true
            decision.reason shouldBe DecisionReason.NotGranted
            val strict = Policies.role(deny = listOf(Policies.rule()))
            Policies.decide(Policies.policy(strict, probingUntil = end)).isAllowed shouldBe false
            Policies.decide(Policies.policy(probingUntil = end), Policies.question(at = end)).isAllowed shouldBe false
        }
    }
})
