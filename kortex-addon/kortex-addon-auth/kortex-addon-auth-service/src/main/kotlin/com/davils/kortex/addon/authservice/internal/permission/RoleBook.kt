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
import com.davils.kortex.addon.authguard.api.model.AgentsPolicy
import com.davils.kortex.addon.authguard.api.model.AgentsRule
import com.davils.kortex.addon.authguard.api.model.AgentsUnit
import com.davils.kortex.addon.authguard.shared.PolicyEvaluator
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

private val shortest: Duration = 60.minutes

internal class RoleBook(val version: PolicyVersion, units: List<OrganizationUnit>) {
    private val roles: Map<String, PolicyRole> =
        (PlatformRoles.roles + version.document.roles).associateBy(PolicyRole::name)

    val names: Set<String> get() = roles.keys

    val exclusions: List<Set<String>> get() = version.document.exclusions

    val policy: AgentsPolicy = AgentsPolicy(
        version = version.version,
        roles = roles.values.map(PolicyRole::told),
        units = units.map { unit -> AgentsUnit(id = unit.id, parent = unit.parent) },
        probingUntil = version.document.probingUntil,
    )

    val evaluator: PolicyEvaluator = PolicyEvaluator(policy)

    fun allows(role: String): List<AgentsRule> = evaluator.allows(role)

    fun denies(role: String): List<AgentsRule> = evaluator.denies(role)

    fun partsOf(role: String): Set<String> = evaluator.partsOf(role)

    fun isApprovalRequired(role: String): Boolean =
        partsOf(role).any { part -> roles[part]?.isApprovalRequired == true }

    fun emergencyOf(role: String): Duration {
        val limits = partsOf(role).mapNotNull { part -> roles[part]?.emergencyMinutes }
        return limits.minOrNull()?.minutes ?: shortest
    }

    fun rivals(role: String): Set<String> {
        val parts = partsOf(role)
        val touched = exclusions.filter { exclusion -> exclusion.any { name -> name in parts } }
        return names.filterTo(LinkedHashSet()) { other ->
            touched.any { exclusion -> exclusion.any { name -> name !in parts && name in partsOf(other) } }
        }
    }

    fun inner(): List<String> = names.filter { role ->
        exclusions.any { exclusion -> partsOf(role).count { part -> part in exclusion } > 1 }
    }
}
