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
import com.davils.kortex.addon.authguard.api.model.AgentsRule
import com.davils.kortex.addon.authguard.shared.ConditionForms
import com.davils.kortex.addon.authservice.internal.configuration.isWritten
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private const val MOST_ROLES: Int = 500
private const val MOST_RULES: Int = 200
private const val MOST_CONDITIONS: Int = 20
private const val MOST_INCLUDES: Int = 100
private const val MOST_EXCLUSIONS: Int = 100
private const val LONGEST_TITLE: Int = 200
private const val LONGEST_DESCRIPTION: Int = 1_000
private const val LONGEST_EMERGENCY: Int = 1_440
private const val SMALLEST_EXCLUSION: Int = 2
private val shortestProbing: Duration = 1.seconds
private val longestProbing: Duration = 14.days
private val roleName: Regex = Regex("[a-z0-9][a-z0-9._-]{0,99}")

internal class PolicyCheck(private val catalog: Set<String>) {
    suspend fun problems(document: PolicyDocument, at: Instant): List<String> {
        val known = (PlatformRoles.roles + document.roles).mapTo(LinkedHashSet(), PolicyRole::name)
        val roles = document.roles.flatMap { role -> problemsOf(role, known) }
        val repeated = document.roles.groupBy(PolicyRole::name).filterValues { found -> found.size > 1 }
        val until = document.probingUntil
        val isProbingShort = until == null || until - at in shortestProbing..longestProbing
        val isBounded = document.roles.size <= MOST_ROLES && document.exclusions.size <= MOST_EXCLUSIONS
        val areExclusions = document.exclusions.all { exclusion ->
            exclusion.size >= SMALLEST_EXCLUSION && known.containsAll(exclusion)
        }
        val whole = mapOf(
            "roles" to isBounded,
            "exclusions" to areExclusions,
            "probingUntil" to isProbingShort,
        )
        val broken = whole.filterValues { isGood -> !isGood }.keys + repeated.keys.map { name -> "roles.$name" }
        return broken.toList() + roles
    }

    private suspend fun problemsOf(role: PolicyRole, known: Set<String>): List<String> {
        val rules = role.allow + role.deny
        val wrong = rules.filterNot { rule -> isKnown(rule) }.map { rule -> "rules.${rule.permission}" }
        val isNamed = roleName.matches(role.name) && !role.name.startsWith(PlatformRoles.PREFIX)
        val isTitled = isWritten(role.title, LONGEST_TITLE)
        val isShort = role.description.orEmpty().length <= LONGEST_DESCRIPTION && rules.size <= MOST_RULES
        val areIncludes = role.includes.size <= MOST_INCLUDES && known.containsAll(role.includes)
        val isEmergency = role.emergencyMinutes == null || role.emergencyMinutes in 1..LONGEST_EMERGENCY
        val parts = mapOf(
            "name" to isNamed,
            "title" to isTitled,
            "rules" to isShort,
            "includes" to areIncludes,
            "emergencyMinutes" to isEmergency,
        )
        val broken = parts.filterValues { isGood -> !isGood }.keys + wrong
        return broken.map { part -> "roles.${role.name}.$part" }
    }

    private suspend fun isKnown(rule: AgentsRule): Boolean {
        val name = rule.permission
        val conditions = rule.conditions.orEmpty()
        val areReadable = conditions.all { found -> ConditionForms.isReadable(found) }
        val isBounded = conditions.size <= MOST_CONDITIONS
        val isGroup = name.endsWith(".*") && catalog.any { known -> known.startsWith(name.dropLast(1)) }
        return areReadable && isBounded && (name == "*" || name in catalog || isGroup)
    }
}
