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
import com.davils.kortex.addon.authguard.api.model.AgentsPermission
import com.davils.kortex.addon.authguard.api.model.AgentsRule
import com.davils.kortex.addon.authservice.internal.configuration.isWritten

private const val LONGEST_REASON: Int = 1_000
private const val PUBLISHED: String = "policy.publish"

internal class PolicyChanges(private val desk: AdminDesk) {
    suspend fun publish(
        operator: Operator,
        base: Long,
        document: PolicyDocument,
        reason: String,
    ): Outcome<PolicyVersion, PermissionRefusal> = desk.changed(operator) { turn ->
        publishedOf(turn = turn, base = base, document = document, reason = reason)
    }

    suspend fun restore(
        operator: Operator,
        base: Long,
        version: Long,
        reason: String,
    ): Outcome<PolicyVersion, PermissionRefusal> = desk.changed(operator) { turn ->
        restoredOf(turn = turn, base = base, former = turn.policies.find(version), reason = reason)
    }

    private suspend fun restoredOf(
        turn: PermissionTurn,
        base: Long,
        former: PolicyVersion?,
        reason: String,
    ): Outcome<PolicyVersion, PermissionRefusal> {
        if (former == null) return Outcome.Failure(PermissionRefusal(PermissionProblem.Unknown))
        return publishedOf(turn = turn, base = base, document = former.document, reason = reason)
    }

    private suspend fun publishedOf(
        turn: PermissionTurn,
        base: Long,
        document: PolicyDocument,
        reason: String,
    ): Outcome<PolicyVersion, PermissionRefusal> {
        val next = PolicyVersion(
            version = turn.book.version.version + 1,
            document = document,
            author = "${turn.operator.subject}",
            reason = reason,
            at = turn.at,
        )
        val refusal = turn.refusal(AdminPermissions.POLICY_WRITE)
            ?: PermissionRefusal(PermissionProblem.Stale).takeIf { turn.book.version.version != base }
            ?: malformed(turn, next)
            ?: conflicting(turn, RoleBook(next, turn.units.list()))
        if (refusal != null) return Outcome.Failure(refusal)
        turn.policies.add(next)
        val details = mapOf("version" to "${next.version}", "reason" to reason)
        turn.record(action = PUBLISHED, outcome = "changed", details = details)
        return Outcome.Success(next)
    }

    private suspend fun malformed(turn: PermissionTurn, next: PolicyVersion): PermissionRefusal? {
        val declared = Catalog(turn.transaction).list()
        val catalog = declared.mapTo(LinkedHashSet(), AgentsPermission::name)
        val isReasoned = isWritten(next.reason, LONGEST_REASON)
        val problems = PolicyCheck(catalog).problems(next.document, turn.at) +
            listOf("reason").filter { !isReasoned }
        return PermissionRefusal(PermissionProblem.Invalid, problems).takeIf { problems.isNotEmpty() }
    }

    private suspend fun conflicting(turn: PermissionTurn, next: RoleBook): PermissionRefusal? {
        val beyond = turn.authority.beyond(widened(turn.book, next), except = emptyList())
        val gone = turn.book.names - next.names
        val isUsed = gone.isNotEmpty() && turn.assignments.isInUse(gone, turn.at)
        val isExcluded = next.inner().isNotEmpty() || turn.assignments.areExcluded(next, turn.at)
        return PermissionRefusal(PermissionProblem.Beyond, beyond).takeIf { beyond.isNotEmpty() }
            ?: PermissionRefusal(PermissionProblem.InUse, gone.toList()).takeIf { isUsed }
            ?: PermissionRefusal(PermissionProblem.Excluded, next.inner()).takeIf { isExcluded }
    }

    private fun widened(book: RoleBook, next: RoleBook): List<AgentsRule> {
        val freed = book.exclusions.filterNot { exclusion ->
            next.exclusions.any { other -> other.containsAll(exclusion) }
        }
        val loosened = next.names.filter { role -> isLoosened(role, book, next) } + freed.flatten()
        val gained = next.names.flatMap { role ->
            val allowed = next.allows(role) - book.allows(role).toSet()
            allowed + (book.denies(role) - next.denies(role).toSet())
        }
        val until = next.version.document.probingUntil
        val before = book.version.document.probingUntil
        val isProbing = until != null && (before == null || until > before)
        val all = listOf(AgentsRule("*")).filter { isProbing }
        return (gained + loosened.flatMap(next::allows) + all).distinct()
    }

    private fun isLoosened(role: String, book: RoleBook, next: RoleBook): Boolean {
        val isUnguarded = book.isApprovalRequired(role) && !next.isApprovalRequired(role)
        val isLonger = next.emergencyOf(role) > book.emergencyOf(role)
        return role in book.names && (isUnguarded || isLonger)
    }
}
