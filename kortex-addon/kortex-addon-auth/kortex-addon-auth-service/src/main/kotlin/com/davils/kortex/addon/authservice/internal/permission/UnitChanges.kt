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

package com.davils.kortex.addon.authservice.internal.permission

import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.addon.authservice.internal.configuration.isWritten

private const val LONGEST_NAME: Int = 200
private const val MOST_UNITS: Int = 10_000
private val unitId: Regex = Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,99}")

internal class UnitChanges(private val desk: AdminDesk) {
    suspend fun put(operator: Operator, unit: OrganizationUnit): Outcome<Unit, PermissionRefusal> =
        desk.changed(operator) { turn ->
            val known = turn.units.list()
            val former = known.firstOrNull { found -> found.id == unit.id }
            val isMoved = former != null && former.parent != unit.parent
            val refusal = turn.refusal(AdminPermissions.GROUPS_WRITE)
                ?: malformed(unit, known)
                ?: turn.refusal(AdminPermissions.ASSIGNMENTS_WRITE).takeIf { isMoved }
            answered(refusal) {
                turn.units.put(unit, turn.at)
                val details = mapOf("unit" to unit.id, "parent" to unit.parent.orEmpty())
                turn.record(action = "unit.put", outcome = "changed", details = details)
            }
        }

    suspend fun remove(operator: Operator, id: String): Outcome<Unit, PermissionRefusal> =
        desk.changed(operator) { turn ->
            val isKnown = turn.units.list().any { unit -> unit.id == id }
            val refusal = turn.refusal(AdminPermissions.GROUPS_WRITE)
                ?: PermissionRefusal(PermissionProblem.Unknown).takeIf { !isKnown }
                ?: PermissionRefusal(PermissionProblem.InUse).takeIf { turn.units.isUsed(id) }
            answered(refusal) {
                val _ = turn.units.remove(id)
                turn.record(action = "unit.remove", outcome = "removed", details = mapOf("unit" to id))
            }
        }

    private fun malformed(unit: OrganizationUnit, known: List<OrganizationUnit>): PermissionRefusal? {
        val parents = known.associate { found -> found.id to found.parent } + (unit.id to unit.parent)
        val passed = mutableSetOf(unit.id)
        val line = generateSequence(unit.parent) { child -> parents[child] }
        val isTop = unit.parent == null
        val isBelow = unit.parent in parents && line.all(passed::add)
        val parts = mapOf(
            "id" to unitId.matches(unit.id),
            "name" to isWritten(unit.name, LONGEST_NAME),
            "parent" to (isTop || isBelow),
            "units" to (parents.size <= MOST_UNITS),
        )
        val broken = parts.filterValues { isGood -> !isGood }.keys.toList()
        return PermissionRefusal(PermissionProblem.Invalid, broken).takeIf { broken.isNotEmpty() }
    }
}
