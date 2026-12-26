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

@file:OptIn(DavilsInternal::class)

package com.davils.kortex.addon.authguard.shared

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.addon.authguard.Assurance
import com.davils.kortex.addon.authguard.api.model.AgentsCondition
import com.davils.kortex.addon.authguard.api.model.AgentsRole
import com.davils.kortex.addon.authguard.api.model.AgentsRoleGrant
import com.davils.kortex.addon.authguard.api.model.AgentsRule
import com.davils.kortex.addon.authguard.fixture.Policies
import com.davils.kortex.addon.authguard.fixture.Tokens
import com.davils.kortex.addon.authguard.permission.DecisionReason
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private const val CLERK: String = "clerk"
private const val VOID: String = "payment.void"
private const val NORTH: String = "north"
private val strong: AgentsCondition = AgentsCondition(kind = "assurance", least = "Multiple")
private val teller: AgentsRole = Policies.role(allow = listOf(Policies.rule(strong)), includes = listOf(CLERK))
private val clerk: AgentsRole = AgentsRole(name = CLERK, deny = listOf(AgentsRule(VOID)))
private val evaluator: PolicyEvaluator = PolicyEvaluator(Policies.policy(teller, clerk))

private suspend fun reason(
    permission: String = Policies.REFUND,
    unit: String? = null,
    assurance: Assurance? = Assurance.Multiple,
    isEarly: Boolean = false,
): DecisionReason {
    val decision = evaluator.decide(
        permission = permission,
        subject = "ada",
        grants = listOf(AgentsRoleGrant(role = Policies.TELLER, unit = unit)),
        at = Tokens.start,
        assurance = assurance,
        authenticatedAt = Tokens.start,
        isEarly = isEarly,
    )
    return decision.reason
}

class PolicyEvaluatorTest : FunSpec({
    context("the policy as the auth service reads it") {
        test("decides as an agent does") {
            reason() shouldBe DecisionReason.Granted
            reason(assurance = Assurance.Single) shouldBe DecisionReason.Unproven
            reason(assurance = null) shouldBe DecisionReason.Unmet
            reason(permission = VOID) shouldBe DecisionReason.Denied
        }

        test("lets a role for a part of the tenant do nothing by itself, but what it forbids counts") {
            reason(unit = NORTH) shouldBe DecisionReason.Unmet
            reason(unit = NORTH, isEarly = true) shouldBe DecisionReason.Granted
            reason(permission = VOID, unit = NORTH) shouldBe DecisionReason.Denied
        }

        test("tells what a role has with the roles it includes") {
            evaluator.allows(Policies.TELLER).map { rule -> rule.permission } shouldBe listOf(Policies.REFUND)
            evaluator.denies(Policies.TELLER).map { rule -> rule.permission } shouldBe listOf(VOID)
            evaluator.partsOf(Policies.TELLER) shouldBe setOf(Policies.TELLER, CLERK)
            evaluator.allows(CLERK) shouldBe emptyList()
            evaluator.partsOf("ghost") shouldBe emptySet()
            evaluator.isWithin(unit = "kiel", ancestor = NORTH) shouldBe true
            evaluator.isWithin(unit = NORTH, ancestor = "kiel") shouldBe false
            evaluator.isWithin(unit = "atlantis", ancestor = NORTH) shouldBe false
        }
    }
})
