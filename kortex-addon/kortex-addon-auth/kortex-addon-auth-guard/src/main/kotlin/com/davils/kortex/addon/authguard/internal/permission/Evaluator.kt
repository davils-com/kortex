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

import com.davils.kortex.addon.authguard.api.model.AgentsRoleGrant
import com.davils.kortex.addon.authguard.api.model.AgentsRule
import com.davils.kortex.addon.authguard.permission.Decision
import com.davils.kortex.addon.authguard.permission.DecisionReason
import com.davils.kortex.addon.authguard.permission.DecisionStep
import com.davils.kortex.addon.authguard.permission.Resource

internal class Evaluator(private val policy: CompiledPolicy) {
    suspend fun decide(grants: List<AgentsRoleGrant>, question: Question): Decision {
        val held = grants.filter { grant -> isValid(grant, question) }
        val steps = held.flatMap { grant ->
            val allows = policy.allows(role = grant.role, permission = question.permission)
            val denies = policy.denies(role = grant.role, permission = question.permission)
            allows.map { rule -> stepOf(grant = grant, rule = rule, isDeny = false, question = question) } +
                denies.map { rule -> stepOf(grant = grant, rule = rule, isDeny = true, question = question) }
        }
        val allowed = Truth.any(steps.filterNot(Step::isDeny).map(Step::truth))
        val denied = Truth.any(steps.filter(Step::isDeny).map(Step::truth))
        val enough = Truth.Unknown.takeIf { question.isEarly } ?: Truth.Yes
        val tooMuch = Truth.Yes.takeIf { question.isEarly } ?: Truth.Unknown
        val proven = Truth.any(steps.filterNot(Step::isDeny).map(Step::provenTruth))
        val isDenied = denied >= tooMuch
        val isAllowed = allowed >= enough
        val reason = DecisionReason.Denied.takeIf { isDenied }
            ?: DecisionReason.Granted.takeIf { isAllowed }
            ?: DecisionReason.NotGranted.takeIf { steps.all(Step::isDeny) }
            ?: DecisionReason.Unproven.takeIf { question.assurance != null && proven >= enough }
            ?: DecisionReason.Unmet
        return Decision(
            permission = question.permission,
            reason = reason,
            version = policy.version,
            isProbed = !isDenied && !isAllowed && policy.isProbing(question.at),
            takenSteps = steps.map(Step::told),
        )
    }

    private fun isValid(grant: AgentsRoleGrant, question: Question): Boolean {
        val isBegun = grant.begin?.let { begin -> begin <= question.at } ?: true
        return isBegun && grant.end?.let { end -> question.at < end } ?: true
    }

    private suspend fun stepOf(grant: AgentsRoleGrant, rule: AgentsRule, isDeny: Boolean, question: Question): Step {
        val scope = scopeOf(grant, question)
        val conditions = rule.conditions.orEmpty().map { condition ->
            condition.kind to Conditions.check(condition, question)
        }
        val parts = listOf("resource" to scope) + conditions
        val others = parts.filter { (kind, _) -> kind != Conditions.ASSURANCE }
        return Step(
            role = grant.role,
            isDeny = isDeny,
            truth = Truth.all(parts.map { (_, truth) -> truth }),
            provenTruth = Truth.all(others.map { (_, truth) -> truth }),
            unmet = parts.filter { (_, truth) -> truth != Truth.Yes }.map { (kind, _) -> kind },
        )
    }

    private fun scopeOf(grant: AgentsRoleGrant, question: Question): Truth {
        val isWhole = listOf(grant.unit, grant.type, grant.resource).all { limit -> limit == null }
        return Truth.Yes.takeIf { isWhole }
            ?: Truth.No.takeUnless { question.isTyped }
            ?: partOf(grant, question.resource)
    }

    private fun partOf(grant: AgentsRoleGrant, resource: Resource?): Truth {
        if (resource == null) return Truth.Unknown
        val limits = listOfNotNull(
            grant.type?.let { type -> Truth.of(type == resource.type) },
            grant.resource?.let { id -> Truth.of(grant.type != null && id == resource.id) },
            grant.unit?.let { unit -> unitOf(limit = unit, unit = resource.unit) },
        )
        return Truth.all(limits)
    }

    private fun unitOf(limit: String, unit: String?): Truth {
        if (unit == null) return Truth.Unknown
        return policy.within(unit = unit, ancestor = limit)
    }

    private class Step(
        val role: String,
        val isDeny: Boolean,
        val truth: Truth,
        val provenTruth: Truth,
        val unmet: List<String>,
    ) {
        fun told(): DecisionStep = DecisionStep(
            role = role,
            isDeny = isDeny,
            isMet = (truth == Truth.Yes).takeIf { truth != Truth.Unknown },
            unmetParts = unmet,
        )
    }
}
