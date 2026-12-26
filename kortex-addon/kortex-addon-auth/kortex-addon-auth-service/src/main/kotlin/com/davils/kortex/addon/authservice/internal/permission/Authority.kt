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

package com.davils.kortex.addon.authservice.internal.permission

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.addon.authguard.api.model.AgentsRoleGrant
import com.davils.kortex.addon.authguard.api.model.AgentsRule
import com.davils.kortex.addon.authguard.permission.DecisionReason
import com.davils.kortex.addon.authguard.shared.PolicyEvaluator
import kotlin.time.Instant

internal class Authority(
    private val operator: Operator,
    private val evaluator: PolicyEvaluator,
    grants: List<AgentsRoleGrant>,
    private val at: Instant,
) {
    private val grants: List<AgentsRoleGrant> = grants.filter { grant -> grant.isBegunAt(at) && grant.isOpenAt(at) }

    suspend fun isAllowed(permission: String, scope: AgentsRoleGrant? = null): Boolean {
        val decision = evaluator.decide(
            permission = permission,
            subject = "${operator.account}",
            grants = grants.map { grant -> widened(grant, scope) },
            at = at,
            assurance = operator.assurance,
            authenticatedAt = operator.authenticatedAt,
            isEarly = false,
        )
        return decision.reason == DecisionReason.Granted
    }

    fun beyond(rules: List<AgentsRule>, except: List<AgentsRule>, scope: AgentsRoleGrant? = null): List<String> {
        val held = grants.filter { grant -> isWithin(scope, grant) }.flatMap { grant -> evaluator.allows(grant.role) }
        val denied = grants.flatMap { grant -> evaluator.denies(grant.role) } - except.toSet()
        val missing = rules.filterNot { rule -> isHeld(rule, held, denied) }
        return missing.map(AgentsRule::permission).distinct()
    }

    private fun isHeld(rule: AgentsRule, held: List<AgentsRule>, denied: List<AgentsRule>): Boolean {
        val conditions = rule.conditions.orEmpty()
        val isDenied = denied.any { deny -> covers(wide = deny, narrow = rule) || covers(wide = rule, narrow = deny) }
        val covering = held.filter { allow -> covers(wide = allow, narrow = rule) }
        val isCovered = covering.any { allow -> conditions.containsAll(allow.conditions.orEmpty()) }
        return isCovered && !isDenied
    }

    private fun covers(wide: AgentsRule, narrow: AgentsRule): Boolean {
        val name = wide.permission
        val isBelow = name.endsWith(BELOW) && narrow.permission.startsWith(name.dropLast(1))
        return name == ALL || name == narrow.permission || isBelow
    }

    private fun widened(grant: AgentsRoleGrant, scope: AgentsRoleGrant?): AgentsRoleGrant =
        AgentsRoleGrant(role = grant.role).takeIf { isAround(scope, grant) } ?: grant

    private fun isWithin(scope: AgentsRoleGrant?, grant: AgentsRoleGrant): Boolean {
        val end = grant.end
        val wanted = scope?.end
        val isInTime = wanted != null && end != null && wanted <= end
        val isLongEnough = end == null || isInTime
        return isLongEnough && isAround(scope, grant)
    }

    private fun isAround(scope: AgentsRoleGrant?, grant: AgentsRoleGrant): Boolean {
        val isType = grant.type == null || grant.type == scope?.type
        val isResource = grant.resource == null || grant.resource == scope?.resource
        val limit = grant.unit
        val unit = scope?.unit
        val isBelow = limit != null && unit != null && evaluator.isWithin(unit = unit, ancestor = limit)
        return isType && isResource && (limit == null || isBelow)
    }

    private companion object {
        private const val ALL: String = "*"
        private const val BELOW: String = ".*"
    }
}
