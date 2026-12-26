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

import com.davils.kortex.addon.authguard.api.model.AgentsPolicy
import com.davils.kortex.addon.authguard.api.model.AgentsRole
import com.davils.kortex.addon.authguard.api.model.AgentsRule
import kotlin.time.Instant

internal class CompiledPolicy(policy: AgentsPolicy) {
    val version: Long = policy.version
    private val probingUntil: Instant? = policy.probingUntil
    private val roles: Map<String, AgentsRole> = policy.roles.associateBy(AgentsRole::name)
    private val parents: Map<String, String?> = policy.units.associate { unit -> unit.id to unit.parent }
    private val wholes: Map<String, List<AgentsRole>> = roles.keys.associateWith(::wholeOf)

    fun allows(role: String): List<AgentsRule> = wholes[role].orEmpty().flatMap { part -> part.allow.orEmpty() }

    fun denies(role: String): List<AgentsRule> = wholes[role].orEmpty().flatMap { part -> part.deny.orEmpty() }

    fun partsOf(role: String): Set<String> = wholes[role].orEmpty().mapTo(LinkedHashSet(), AgentsRole::name)

    fun allows(role: String, permission: String): List<AgentsRule> =
        allows(role).filter { rule -> covers(rule, permission) }

    fun denies(role: String, permission: String): List<AgentsRule> =
        denies(role).filter { rule -> covers(rule, permission) }

    fun within(unit: String, ancestor: String): Truth {
        val passed = mutableSetOf<String>()
        val line = generateSequence(unit) { child -> parents[child] }
        val isWithin = line.takeWhile(passed::add).any { found -> found == ancestor }
        return Truth.of(isWithin).takeIf { unit in parents } ?: Truth.Unknown
    }

    fun isProbing(at: Instant): Boolean = probingUntil != null && at < probingUntil

    private fun wholeOf(name: String): List<AgentsRole> {
        val found = linkedMapOf<String, AgentsRole>()
        val waiting = ArrayDeque(listOf(name))
        while (waiting.isNotEmpty()) {
            val role = roles[waiting.removeFirst()]?.takeIf { next -> next.name !in found } ?: continue
            found[role.name] = role
            waiting += role.includes.orEmpty()
        }
        return found.values.toList()
    }

    private fun covers(rule: AgentsRule, permission: String): Boolean {
        val name = rule.permission
        val isBelow = name.endsWith(BELOW) && permission.startsWith(name.dropLast(1))
        return name == ALL || name == permission || isBelow
    }

    companion object {
        val EMPTY: AgentsPolicy = AgentsPolicy(version = 0, roles = emptyList(), units = emptyList())
        const val ALL: String = "*"
        const val BELOW: String = ".*"
    }
}
