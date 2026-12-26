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

package com.davils.kortex.addon.authservice.fixture

import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.addon.authguard.Assurance
import com.davils.kortex.addon.authguard.api.model.AgentsPermission
import com.davils.kortex.addon.authguard.api.model.AgentsRoleGrant
import com.davils.kortex.addon.authservice.internal.account.AccountState
import com.davils.kortex.addon.authservice.internal.account.Accounts
import com.davils.kortex.addon.authservice.internal.account.Identifier
import com.davils.kortex.addon.authservice.internal.account.IdentifierKind
import com.davils.kortex.addon.authservice.internal.account.NewAccount
import com.davils.kortex.addon.authservice.internal.permission.AdminDesk
import com.davils.kortex.addon.authservice.internal.permission.AdminPermissions
import com.davils.kortex.addon.authservice.internal.permission.Assignment
import com.davils.kortex.addon.authservice.internal.permission.AssignmentKind
import com.davils.kortex.addon.authservice.internal.permission.AssignmentState
import com.davils.kortex.addon.authservice.internal.permission.Assignments
import com.davils.kortex.addon.authservice.internal.permission.Catalog
import com.davils.kortex.addon.authservice.internal.permission.NewAssignment
import com.davils.kortex.addon.authservice.internal.permission.Operator
import com.davils.kortex.addon.authservice.internal.permission.PermissionProblem
import com.davils.kortex.addon.authservice.internal.permission.PermissionRefusal
import com.davils.kortex.addon.authservice.internal.permission.PlatformRoles
import com.davils.kortex.addon.authservice.internal.permission.PolicyDocument
import com.davils.kortex.addon.authservice.internal.permission.RightsReader
import com.davils.kortex.addon.authservice.internal.permission.Subject
import com.davils.kortex.addon.authservice.internal.permission.SubjectKind
import kotlin.uuid.Uuid

internal class RoleBench private constructor(val bench: LoginBench, val owner: Operator) {
    val alarms: MutableList<String> = mutableListOf()
    val desk: AdminDesk = AdminDesk(
        owner = bench.tenantId,
        database = bench.tenants,
        tools = bench.tools,
        alarm = alarms::add,
    )

    suspend fun person(name: String, assurance: Assurance = Assurance.Multiple): Operator =
        personOf(bench, name, assurance)

    suspend fun publish(document: PolicyDocument, by: Operator = owner): Long {
        val base = bench.within { RightsReader(this, bench.tenantId).book() }.version.version
        val published = desk.policies.publish(operator = by, base = base, document = document, reason = REASON)
        return published.given().version
    }

    suspend fun give(
        to: Operator,
        grant: AgentsRoleGrant,
        by: Operator = owner,
        kind: AssignmentKind = AssignmentKind.Standing,
    ): Outcome<Assignment, PermissionRefusal> = give(to = to.subject, grant = grant, by = by, kind = kind)

    suspend fun give(
        to: Subject,
        grant: AgentsRoleGrant,
        by: Operator = owner,
        kind: AssignmentKind = AssignmentKind.Standing,
    ): Outcome<Assignment, PermissionRefusal> =
        desk.assignments.add(by, NewAssignment(subject = to, kind = kind, grant = grant, reason = REASON))

    suspend fun rolesOf(person: Operator): List<String> {
        val rights = bench.within {
            RightsReader(this, bench.tenantId).rightsOf(person.subject, bench.clock.now())
        }
        return rights.grants.map(AgentsRoleGrant::role)
    }

    companion object {
        const val REASON: String = "Ticket 4711"
        const val REFUND: String = "payment.refund"
        const val READ: String = "payment.read"

        suspend fun open(isOwned: Boolean = true, block: suspend (RoleBench) -> Unit) {
            AuthDatabase(Servers.shared()).migrated { database ->
                val bench = LoginBench.of(database)
                val owner = personOf(bench, "owner", Assurance.Multiple)
                val catalog = listOf(REFUND, READ).map { name ->
                    AgentsPermission(name = name, title = name, isCritical = false)
                }
                bench.within {
                    val known = Catalog(this)
                    check(known.declare("spiffe://acme/payment", catalog, bench.clock.now()))
                    check(known.declare(AdminPermissions.OWNER, AdminPermissions.catalog, bench.clock.now()))
                    val first = Assignment(
                        id = Uuid.random(),
                        subject = owner.subject,
                        kind = AssignmentKind.Standing,
                        state = AssignmentState.Active,
                        grant = AgentsRoleGrant(role = PlatformRoles.OWNER),
                        reason = REASON,
                        author = "start",
                        at = bench.clock.now(),
                    )
                    if (isOwned) Assignments(this, bench.tenantId).add(first)
                }
                block(RoleBench(bench, owner))
            }
        }

        private suspend fun personOf(bench: LoginBench, name: String, assurance: Assurance): Operator {
            val account = NewAccount(
                id = Uuid.random(),
                state = AccountState.Active,
                identifiers = listOfNotNull(Identifier.of(IdentifierKind.Username, name)),
                password = null,
            )
            bench.within { Accounts(this, bench.tenantId).add(account, bench.clock.now()) }
            return Operator(
                account = account.id,
                assurance = assurance,
                authenticatedAt = bench.clock.now(),
                network = null,
            )
        }
    }
}

internal fun Outcome<*, PermissionRefusal>.problem(): PermissionProblem? = when (this) {
    is Outcome.Success -> null
    is Outcome.Failure -> failure.problem
}

internal fun <T> Outcome<T, PermissionRefusal>.given(): T = when (this) {
    is Outcome.Success -> value
    is Outcome.Failure -> error("The change was refused: $failure")
}

internal fun subjectOf(group: Uuid): Subject = Subject(SubjectKind.Group, "$group")
