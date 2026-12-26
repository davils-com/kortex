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

package com.davils.kortex.addon.authservice.internal.administration

import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.addon.authguard.api.model.AgentsPermission
import com.davils.kortex.addon.authservice.internal.account.AccountState
import com.davils.kortex.addon.authservice.internal.account.Accounts
import com.davils.kortex.addon.authservice.internal.account.Identifier
import com.davils.kortex.addon.authservice.internal.audit.AuditFilter
import com.davils.kortex.addon.authservice.internal.audit.AuditRecord
import com.davils.kortex.addon.authservice.internal.audit.AuditTrail
import com.davils.kortex.addon.authservice.internal.factor.Factors
import com.davils.kortex.addon.authservice.internal.permission.AdminDesk
import com.davils.kortex.addon.authservice.internal.permission.AdminPermissions
import com.davils.kortex.addon.authservice.internal.permission.Assignment
import com.davils.kortex.addon.authservice.internal.permission.Catalog
import com.davils.kortex.addon.authservice.internal.permission.Group
import com.davils.kortex.addon.authservice.internal.permission.Operator
import com.davils.kortex.addon.authservice.internal.permission.OrganizationUnit
import com.davils.kortex.addon.authservice.internal.permission.PermissionProblem
import com.davils.kortex.addon.authservice.internal.permission.PermissionRefusal
import com.davils.kortex.addon.authservice.internal.permission.PermissionTurn
import com.davils.kortex.addon.authservice.internal.permission.PolicyVersion
import com.davils.kortex.addon.authservice.internal.permission.Subject
import com.davils.kortex.addon.authservice.internal.permission.SubjectKind
import com.davils.kortex.addon.authservice.internal.permission.answered
import kotlin.uuid.Uuid

private const val MOST_ACTIVITY: Int = 1_000

internal class AdminReading(private val desk: AdminDesk) {
    suspend fun accounts(
        operator: Operator,
        state: AccountState?,
        after: Uuid?,
        limit: Int,
    ): Outcome<List<ListedAccount>, PermissionRefusal> = read(operator, AdminPermissions.ACCOUNTS_READ) { turn ->
        AccountDirectory(turn.transaction, turn.owner).page(state = state, after = after, limit = limit)
    }

    suspend fun named(operator: Operator, name: String): Outcome<List<ListedAccount>, PermissionRefusal> =
        read(operator, AdminPermissions.ACCOUNTS_READ) { turn -> named(turn, name) }

    suspend fun account(operator: Operator, id: Uuid): Outcome<AccountDetails, PermissionRefusal> =
        desk.read(operator) { turn ->
            val found = AccountDirectory(turn.transaction, turn.owner).find(id)
            val details = found?.let { account -> detailsOf(turn, account) }
            known(turn.refusal(AdminPermissions.ACCOUNTS_READ), details)
        }

    suspend fun permissions(operator: Operator): Outcome<List<AgentsPermission>, PermissionRefusal> =
        read(operator, AdminPermissions.POLICY_READ) { turn -> Catalog(turn.transaction).list() }

    suspend fun policy(operator: Operator, version: Long?): Outcome<PolicyVersion, PermissionRefusal> =
        desk.read(operator) { turn ->
            val wanted = version?.let { number -> turn.policies.find(number) }
            val found = wanted ?: turn.book.version.takeIf { version == null }
            known(turn.refusal(AdminPermissions.POLICY_READ), found)
        }

    suspend fun versions(
        operator: Operator,
        before: Long?,
        limit: Int,
    ): Outcome<List<PolicyVersion>, PermissionRefusal> = read(operator, AdminPermissions.POLICY_READ) { turn ->
        turn.policies.before(before ?: Long.MAX_VALUE, limit)
    }

    suspend fun units(operator: Operator): Outcome<List<OrganizationUnit>, PermissionRefusal> =
        read(operator, AdminPermissions.GROUPS_READ) { turn -> turn.units.list() }

    suspend fun groups(operator: Operator, after: Uuid?, limit: Int): Outcome<List<Group>, PermissionRefusal> =
        read(operator, AdminPermissions.GROUPS_READ) { turn -> turn.groups.page(after, limit) }

    suspend fun members(
        operator: Operator,
        group: Uuid,
        after: Uuid?,
        limit: Int,
    ): Outcome<List<Uuid>, PermissionRefusal> = read(operator, AdminPermissions.GROUPS_READ) { turn ->
        turn.groups.members(id = group, after = after, limit = limit)
    }

    suspend fun assignments(
        operator: Operator,
        subject: Subject?,
        role: String?,
        after: Uuid?,
        limit: Int,
    ): Outcome<List<Assignment>, PermissionRefusal> = read(operator, AdminPermissions.ASSIGNMENTS_READ) { turn ->
        turn.assignments.page(subject = subject, role = role, after = after, limit = limit)
    }

    suspend fun own(operator: Operator): Outcome<List<Assignment>, PermissionRefusal> = desk.read(operator) { turn ->
        Outcome.Success(turn.assignments.heldBy(operator.subject, turn.at))
    }

    suspend fun personal(operator: Operator): Outcome<PersonalRecord, PermissionRefusal> =
        desk.changed(operator) { turn ->
            val groups = turn.groups.of(operator.account).mapNotNull { id -> turn.groups.find(id) }
            val filter = AuditFilter(account = operator.account, limit = MOST_ACTIVITY)
            val record = PersonalRecord(
                groups = groups,
                assignments = turn.assignments.heldBy(operator.subject, turn.at),
                activity = AuditTrail(turn.transaction, turn.owner).page(filter),
            )
            turn.record(action = "account.export", outcome = "told", details = emptyMap())
            Outcome.Success(record)
        }

    suspend fun audit(operator: Operator, filter: AuditFilter): Outcome<List<AuditRecord>, PermissionRefusal> =
        read(operator, AdminPermissions.AUDIT_READ) { turn ->
            AuditTrail(turn.transaction, turn.owner).page(filter)
        }

    private fun <T : Any> known(refusal: PermissionRefusal?, found: T?): Outcome<T, PermissionRefusal> {
        val problem = refusal ?: PermissionRefusal(PermissionProblem.Unknown)
        if (refusal != null || found == null) return Outcome.Failure(problem)
        return Outcome.Success(found)
    }

    private suspend fun named(turn: PermissionTurn, name: String): List<ListedAccount> {
        val identifier = Identifier.guess(name) ?: return emptyList()
        return AccountDirectory(turn.transaction, turn.owner).named(identifier.lookup)
    }

    private suspend fun detailsOf(turn: PermissionTurn, account: ListedAccount): AccountDetails {
        val factors = Factors(transaction = turn.transaction, tenant = turn.owner, account = account.id)
        return AccountDetails(
            account = account,
            identifiers = Accounts(turn.transaction, turn.owner).identifiers(account.id),
            methods = factors.methods(),
            groups = turn.groups.of(account.id),
            assignments = turn.assignments.heldBy(Subject(SubjectKind.User, "${account.id}"), turn.at),
        )
    }

    private suspend fun <T> read(
        operator: Operator,
        permission: String,
        block: suspend (PermissionTurn) -> T,
    ): Outcome<T, PermissionRefusal> = desk.read(operator) { turn ->
        answered(turn.refusal(permission)) { block(turn) }
    }
}
