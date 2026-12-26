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

package com.davils.kortex.addon.authguard.fixture

import com.davils.konnect.internetprotocol.address.IpAddress
import com.davils.kortex.addon.authguard.Assurance
import com.davils.kortex.addon.authguard.api.model.AgentsCondition
import com.davils.kortex.addon.authguard.api.model.AgentsPolicy
import com.davils.kortex.addon.authguard.api.model.AgentsRole
import com.davils.kortex.addon.authguard.api.model.AgentsRoleGrant
import com.davils.kortex.addon.authguard.api.model.AgentsRule
import com.davils.kortex.addon.authguard.api.model.AgentsUnit
import com.davils.kortex.addon.authguard.internal.permission.CompiledPolicy
import com.davils.kortex.addon.authguard.internal.permission.Evaluator
import com.davils.kortex.addon.authguard.internal.permission.Question
import com.davils.kortex.addon.authguard.permission.Attribute
import com.davils.kortex.addon.authguard.permission.Decision
import com.davils.kortex.addon.authguard.permission.DecisionReason
import com.davils.kortex.addon.authguard.permission.Resource
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

internal object Policies {
    const val REFUND: String = "payment.refund"
    const val TELLER: String = "teller"
    const val ACCOUNT: String = "account"
    val held: List<AgentsRoleGrant> = listOf(AgentsRoleGrant(role = TELLER))
    val units: List<AgentsUnit> = listOf(
        AgentsUnit(id = "bank"),
        AgentsUnit(id = "north", parent = "bank"),
        AgentsUnit(id = "kiel", parent = "north"),
        AgentsUnit(id = "south", parent = "bank"),
    )

    fun rule(vararg conditions: AgentsCondition, permission: String = REFUND): AgentsRule =
        AgentsRule(permission = permission, conditions = conditions.toList())

    fun role(
        name: String = TELLER,
        allow: List<AgentsRule> = emptyList(),
        deny: List<AgentsRule> = emptyList(),
        includes: List<String> = emptyList(),
    ): AgentsRole = AgentsRole(name = name, includes = includes, allow = allow, deny = deny)

    fun policy(vararg roles: AgentsRole, probingUntil: Instant? = null): AgentsPolicy =
        AgentsPolicy(version = 3, probingUntil = probingUntil, roles = roles.toList(), units = units)

    fun account(unit: String? = null, owner: String? = null, id: String = "a-1"): Resource =
        Resource(type = ACCOUNT, id = id, unit = unit, owner = owner)

    fun question(
        resource: Resource? = null,
        isTyped: Boolean = resource != null,
        isEarly: Boolean = false,
        attributes: Map<String, Attribute> = emptyMap(),
        address: String = "10.1.2.3",
        at: Instant = Tokens.start,
        assurance: Assurance? = Assurance.Single,
        authenticatedAt: Instant? = Tokens.start - 10.minutes,
    ): Question = Question(
        permission = REFUND,
        subject = "ada",
        at = at,
        isTyped = isTyped,
        isEarly = isEarly,
        resource = resource,
        attributes = attributes,
        address = IpAddress.parseOrNull(address),
        assurance = assurance,
        authenticatedAt = authenticatedAt,
    )

    suspend fun decide(
        policy: AgentsPolicy,
        question: Question = question(),
        grants: List<AgentsRoleGrant> = held,
    ): Decision = Evaluator(CompiledPolicy(policy)).decide(grants, question)

    suspend fun reason(condition: AgentsCondition, question: Question): DecisionReason =
        decide(policy(role(allow = listOf(rule(condition)))), question).reason

    suspend fun denial(condition: AgentsCondition, question: Question): DecisionReason {
        val both = role(allow = listOf(rule()), deny = listOf(rule(condition)))
        return decide(policy(both), question).reason
    }
}
