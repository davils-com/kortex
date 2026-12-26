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

import com.davils.kortex.addon.authguard.Assurance
import com.davils.kortex.addon.authguard.api.model.AgentsRoleGrant
import com.davils.kortex.addon.authservice.internal.audit.Audit
import com.davils.kortex.addon.authservice.internal.audit.AuditEntry
import com.davils.kortex.addon.authservice.internal.login.Toolbox
import com.davils.kostgres.core.transaction.Transaction
import kotlin.time.Instant
import kotlin.uuid.Uuid

internal class PermissionTurn(
    val transaction: Transaction,
    val owner: Uuid,
    val operator: Operator,
    val book: RoleBook,
    val authority: Authority,
    val at: Instant,
    private val tools: Toolbox,
) {
    val assignments: Assignments = Assignments(transaction, owner)
    val groups: Groups = Groups(transaction, owner)
    val units: Units = Units(transaction, owner)
    val policies: Policies = Policies(transaction, owner)

    fun nextId(): Uuid = tools.ids.next()

    suspend fun refusal(permission: String, scope: AgentsRoleGrant? = null): PermissionRefusal? {
        val isAllowed = authority.isAllowed(permission, scope)
        val isStrong = operator.assurance.satisfies(Assurance.Multiple)
        return PermissionRefusal(PermissionProblem.NotAllowed, listOf(permission)).takeIf { !isAllowed }
            ?: PermissionRefusal(PermissionProblem.Weak).takeIf { !isStrong }
    }

    suspend fun isOwn(subject: Subject): Boolean {
        val group = subject.uuid?.takeIf { subject.kind == SubjectKind.Group }
        val isMember = group != null && group in groups.of(operator.account)
        return subject == operator.subject || isMember
    }

    suspend fun record(action: String, outcome: String, details: Map<String, String>) {
        val entry = AuditEntry(
            action = action,
            outcome = outcome,
            account = operator.account,
            network = operator.network,
            details = details,
        )
        Audit(transaction = transaction, tenant = owner, ids = tools.ids).add(entry, at)
    }
}
