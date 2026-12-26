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

package com.davils.kortex.addon.authguard.shared

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.addon.authguard.Assurance
import com.davils.kortex.addon.authguard.api.model.AgentsPolicy
import com.davils.kortex.addon.authguard.api.model.AgentsRoleGrant
import com.davils.kortex.addon.authguard.api.model.AgentsRule
import com.davils.kortex.addon.authguard.internal.permission.CompiledPolicy
import com.davils.kortex.addon.authguard.internal.permission.Evaluator
import com.davils.kortex.addon.authguard.internal.permission.Question
import com.davils.kortex.addon.authguard.internal.permission.Truth
import com.davils.kortex.addon.authguard.permission.Decision
import kotlin.time.Instant

/**
 * Reads the policy of a tenant as the agents do, for the auth service itself.
 *
 * Immutable and thread-safe.
 *
 * @param policy the policy.
 * @since 1.0.0
 */
@DavilsInternal
public class PolicyEvaluator(policy: AgentsPolicy) {
    private val compiled: CompiledPolicy = CompiledPolicy(policy)

    /**
     * Decides about a permission of the auth service. A role that is limited to a part of the tenant allows nothing by
     * itself, and what it forbids counts for the whole tenant.
     *
     * @param permission the name of the permission.
     * @param subject whoever asks.
     * @param grants the roles they have.
     * @param at the time.
     * @param assurance how strong their login was.
     * @param authenticatedAt when they signed in.
     * @param isEarly whether a role that is limited to a part of the tenant is enough, because the caller checks the
     * part itself.
     * @return the decision.
     * @since 1.0.0
     */
    public suspend fun decide(
        permission: String,
        subject: String,
        grants: List<AgentsRoleGrant>,
        at: Instant,
        assurance: Assurance?,
        authenticatedAt: Instant?,
        isEarly: Boolean,
    ): Decision {
        val question = Question(
            permission = permission,
            subject = subject,
            at = at,
            isTyped = true,
            isEarly = isEarly,
            assurance = assurance,
            authenticatedAt = authenticatedAt,
        )
        return Evaluator(compiled).decide(grants, question)
    }

    /**
     * Lists what a role allows, with the roles it includes.
     *
     * @param role the name of the role.
     * @return the rules; none for a role that does not exist.
     * @since 1.0.0
     */
    public fun allows(role: String): List<AgentsRule> = compiled.allows(role)

    /**
     * Lists what a role forbids, with the roles it includes.
     *
     * @param role the name of the role.
     * @return the rules; none for a role that does not exist.
     * @since 1.0.0
     */
    public fun denies(role: String): List<AgentsRule> = compiled.denies(role)

    /**
     * Names a role and every role it includes.
     *
     * @param role the name of the role.
     * @return the names; none for a role that does not exist.
     * @since 1.0.0
     */
    public fun partsOf(role: String): Set<String> = compiled.partsOf(role)

    /**
     * Tells whether a unit is another one or below it.
     *
     * @param unit the unit.
     * @param ancestor the other unit.
     * @return `true` if it is.
     * @since 1.0.0
     */
    public fun isWithin(unit: String, ancestor: String): Boolean =
        compiled.within(unit = unit, ancestor = ancestor) == Truth.Yes
}
