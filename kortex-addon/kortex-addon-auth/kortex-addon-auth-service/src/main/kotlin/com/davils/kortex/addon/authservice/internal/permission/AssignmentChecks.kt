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

import com.davils.kortex.addon.authguard.api.model.AgentsRoleGrant
import com.davils.kortex.addon.authservice.internal.account.AccountState
import com.davils.kortex.addon.authservice.internal.account.Accounts
import com.davils.kortex.addon.authservice.internal.client.Clients
import com.davils.kortex.addon.authservice.internal.configuration.isFitting
import com.davils.kortex.addon.authservice.internal.configuration.isWritten

private const val LONGEST_REASON: Int = 1_000
private const val LONGEST_ID: Int = 200
private const val LONGEST_TYPE: Int = 100
private const val SERVICE: String = "spiffe://"

private val states: Set<AccountState> = AccountState.entries.toSet() - AccountState.Disabled

internal class AssignmentChecks(private val turn: PermissionTurn) {
    suspend fun refusal(wanted: NewAssignment): PermissionRefusal? {
        val subject = wanted.subject
        val grant = wanted.grant
        return turn.refusal(AdminPermissions.ASSIGNMENTS_WRITE, grant)
            ?: malformed(wanted)
            ?: PermissionRefusal(PermissionProblem.Unknown, listOf("subject")).takeIf { !isKnown(subject) }
            ?: PermissionRefusal(PermissionProblem.Own).takeIf { turn.isOwn(subject) }
            ?: beyond(grant)
            ?: PermissionRefusal(PermissionProblem.Excluded).takeIf { isExcluded(subject, grant.role) }
    }

    fun beyond(grant: AgentsRoleGrant): PermissionRefusal? {
        val rules = turn.book.allows(grant.role)
        val beyond = turn.authority.beyond(rules, except = turn.book.denies(grant.role), scope = grant)
        return PermissionRefusal(PermissionProblem.Beyond, beyond).takeIf { beyond.isNotEmpty() }
    }

    fun beyondTaking(grant: AgentsRoleGrant): PermissionRefusal? {
        val rules = turn.book.denies(grant.role)
        val beyond = turn.authority.beyond(rules, except = emptyList(), scope = grant)
        return PermissionRefusal(PermissionProblem.Beyond, beyond).takeIf { beyond.isNotEmpty() }
    }

    suspend fun isExcluded(subject: Subject, role: String): Boolean {
        val rivals = turn.book.rivals(role)
        val group = subject.uuid?.takeIf { subject.kind == SubjectKind.Group && rivals.isNotEmpty() }
        val held = turn.assignments.heldBy(subject, turn.at).map { assignment -> assignment.grant.role }
        val isHeldInGroup = group?.let { id -> turn.assignments.isHeldInGroup(id, rivals, turn.at) } ?: false
        return isHeldInGroup || held.any { name -> name in rivals }
    }

    suspend fun isKnown(subject: Subject): Boolean = when (subject.kind) {
        SubjectKind.User -> {
            val account = subject.uuid?.let { id -> Accounts(turn.transaction, turn.owner).get(id) }
            account?.state in states
        }

        SubjectKind.Group -> {
            subject.uuid?.let { id -> turn.groups.find(id) } != null
        }

        SubjectKind.Client -> {
            Clients(turn.transaction, turn.owner).find(subject.id) != null
        }

        SubjectKind.Service -> {
            subject.id.startsWith(SERVICE) && subject.id.length in SERVICE.length + 1..LONGEST_ID
        }
    }

    private suspend fun malformed(wanted: NewAssignment): PermissionRefusal? {
        val grant = wanted.grant
        val isPerson = wanted.subject.kind in setOf(SubjectKind.User, SubjectKind.Group)
        val kinds = listOf(AssignmentKind.Standing) + listOf(AssignmentKind.Eligible).filter { isPerson }
        val isGuarded = turn.book.isApprovalRequired(grant.role) && wanted.subject.kind == SubjectKind.Group
        val isUnit = grant.unit?.let { unit -> turn.units.list().any { known -> known.id == unit } } ?: true
        val parts = mapOf(
            "role" to (grant.role in turn.book.names && !isGuarded),
            "unit" to isUnit,
            "resource" to isResource(grant),
            "time" to isTimed(grant),
            "kind" to (wanted.kind in kinds),
            "reason" to isWritten(wanted.reason, LONGEST_REASON),
        )
        val broken = parts.filterValues { isGood -> !isGood }.keys.toList()
        return PermissionRefusal(PermissionProblem.Invalid, broken).takeIf { broken.isNotEmpty() }
    }

    private fun isResource(grant: AgentsRoleGrant): Boolean {
        val isTyped = isFitting(grant.type, LONGEST_TYPE)
        val isNamed = isFitting(grant.resource, LONGEST_ID)
        return isTyped && isNamed && (grant.resource == null || grant.type != null)
    }

    private fun isTimed(grant: AgentsRoleGrant): Boolean {
        val end = grant.end
        val begin = grant.begin ?: turn.at
        return end == null || end > maxOf(a = begin, b = turn.at)
    }
}
