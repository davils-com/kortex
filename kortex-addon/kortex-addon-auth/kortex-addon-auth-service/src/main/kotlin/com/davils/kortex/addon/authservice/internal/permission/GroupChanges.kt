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
import kotlin.uuid.Uuid

private const val LONGEST_NAME: Int = 200
private const val GROUP: String = "group"
private const val ACCOUNT: String = "account"
private const val CHANGED: String = "changed"

internal class GroupChanges(private val desk: AdminDesk) {
    suspend fun add(operator: Operator, name: String): Outcome<Group, PermissionRefusal> =
        desk.changed(operator) { turn ->
            val group = Group(id = turn.nextId(), name = name)
            answered(named(turn, group)) { stored(turn, group) }
        }

    suspend fun rename(operator: Operator, id: Uuid, name: String): Outcome<Group, PermissionRefusal> =
        desk.changed(operator) { turn ->
            val group = Group(id = id, name = name)
            val refusal = named(turn, group) ?: unknown.takeIf { turn.groups.find(id) == null }
            answered(refusal) { stored(turn, group) }
        }

    suspend fun remove(operator: Operator, id: Uuid): Outcome<Unit, PermissionRefusal> =
        desk.changed(operator) { turn ->
            val refusal = turn.refusal(AdminPermissions.GROUPS_WRITE)
                ?: unknown.takeIf { turn.groups.find(id) == null }
                ?: untaken(turn, id)
            answered(refusal) {
                val _ = turn.groups.remove(id)
                turn.record(action = "group.remove", outcome = "removed", details = detailsOf(id))
            }
        }

    suspend fun join(operator: Operator, id: Uuid, account: Uuid): Outcome<Unit, PermissionRefusal> =
        desk.changed(operator) { turn ->
            val member = Subject(SubjectKind.User, "$account")
            val isKnown = turn.groups.find(id) != null && AssignmentChecks(turn).isKnown(member)
            val refusal = turn.refusal(AdminPermissions.GROUPS_WRITE)
                ?: unknown.takeIf { !isKnown }
                ?: ungiven(turn, id, member)
            answered(refusal) {
                val _ = turn.groups.join(id = id, account = account, at = turn.at)
                val details = detailsOf(id, account)
                turn.record(action = "group.join", outcome = CHANGED, details = details)
            }
        }

    suspend fun leave(operator: Operator, id: Uuid, account: Uuid): Outcome<Unit, PermissionRefusal> =
        desk.changed(operator) { turn ->
            val isMember = id in turn.groups.of(account)
            val refusal = turn.refusal(AdminPermissions.GROUPS_WRITE)
                ?: unknown.takeIf { !isMember }
                ?: untaken(turn, id)
            answered(refusal) {
                val _ = turn.groups.leave(id, account)
                val details = detailsOf(id, account)
                turn.record(action = "group.leave", outcome = CHANGED, details = details)
            }
        }

    private fun detailsOf(group: Uuid, account: Uuid? = null): Map<String, String> =
        mapOf(GROUP to "$group") + listOfNotNull(account).associate { member -> ACCOUNT to "$member" }

    private suspend fun named(turn: PermissionTurn, group: Group): PermissionRefusal? {
        val isNamed = isWritten(group.name, LONGEST_NAME)
        return turn.refusal(AdminPermissions.GROUPS_WRITE)
            ?: PermissionRefusal(PermissionProblem.Invalid, listOf("name")).takeIf { !isNamed }
            ?: PermissionRefusal(PermissionProblem.Taken).takeIf { turn.groups.isTaken(group) }
    }

    private suspend fun ungiven(turn: PermissionTurn, group: Uuid, member: Subject): PermissionRefusal? {
        val checks = AssignmentChecks(turn)
        val given = turn.assignments.heldBy(subjectOf(group), turn.at)
        val isOwn = member == turn.operator.subject && given.isNotEmpty()
        val isGuarded = given.any { assignment -> turn.book.isApprovalRequired(assignment.grant.role) }
        val refusals = given.asSequence().map(Assignment::grant)
        return PermissionRefusal(PermissionProblem.Own).takeIf { isOwn }
            ?: PermissionRefusal(PermissionProblem.Invalid, listOf(GROUP)).takeIf { isGuarded }
            ?: refusals.firstNotNullOfOrNull { grant ->
                turn.refusal(AdminPermissions.ASSIGNMENTS_WRITE, grant)
                    ?: checks.beyond(grant)
                    ?: PermissionRefusal(PermissionProblem.Excluded).takeIf { checks.isExcluded(member, grant.role) }
            }
    }

    private suspend fun untaken(turn: PermissionTurn, group: Uuid): PermissionRefusal? {
        val given = turn.assignments.heldBy(subjectOf(group), turn.at)
        return given.firstNotNullOfOrNull { assignment -> AssignmentChecks(turn).beyondTaking(assignment.grant) }
    }

    private fun subjectOf(group: Uuid): Subject = Subject(SubjectKind.Group, "$group")

    private suspend fun stored(turn: PermissionTurn, group: Group): Group {
        turn.groups.put(group, turn.at)
        val details = detailsOf(group.id) + ("name" to group.name)
        turn.record(action = "group.put", outcome = CHANGED, details = details)
        return group
    }

    private companion object {
        private val unknown: PermissionRefusal = PermissionRefusal(PermissionProblem.Unknown)
    }
}
