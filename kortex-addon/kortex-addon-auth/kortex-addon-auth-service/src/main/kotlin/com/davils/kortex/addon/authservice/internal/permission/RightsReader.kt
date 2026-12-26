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

import com.davils.kortex.addon.authguard.api.model.AgentsRights
import com.davils.kortex.addon.authguard.api.model.AgentsRoleGrant
import com.davils.kortex.addon.authservice.internal.account.AccountState
import com.davils.kortex.addon.authservice.internal.account.Accounts
import com.davils.kostgres.core.transaction.Transaction
import kotlin.time.Instant
import kotlin.uuid.Uuid

internal class RightsReader(private val transaction: Transaction, private val owner: Uuid) {
    suspend fun book(): RoleBook {
        val version = Policies(transaction, owner).current()
        return RoleBook(version, Units(transaction, owner).list())
    }

    suspend fun rightsOf(subject: Subject, at: Instant): AgentsRights {
        val account = subject.uuid?.takeIf { subject.kind == SubjectKind.User }
        val groups = account?.let { id -> Groups(transaction, owner).of(id) }.orEmpty()
        return AgentsRights(groups = groups.map { group -> "$group" }, grants = grantsOf(subject, at))
    }

    suspend fun grantsOf(subject: Subject, at: Instant): List<AgentsRoleGrant> {
        if (!isOpen(subject)) return emptyList()
        val held = Assignments(transaction, owner).heldBy(subject, at)
        val active = held.filter { assignment ->
            assignment.state == AssignmentState.Active && assignment.kind != AssignmentKind.Eligible
        }
        return active.map(Assignment::grant)
    }

    private suspend fun isOpen(subject: Subject): Boolean {
        if (subject.kind != SubjectKind.User) return true
        val account = subject.uuid?.let { id -> Accounts(transaction, owner).get(id) }
        return account?.state == AccountState.Active
    }
}
