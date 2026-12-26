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
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.flatMap
import com.davils.kore.core.outcome.mapFailure
import com.davils.kortex.addon.authservice.internal.administration.AccountChanges
import com.davils.kortex.addon.authservice.internal.administration.AdminReading
import com.davils.kortex.addon.authservice.internal.login.Toolbox
import com.davils.kortex.addon.authservice.internal.store.TenantDatabase
import com.davils.kortex.addon.authservice.internal.store.takeTurn
import com.davils.kostgres.core.transaction.Transaction
import kotlin.uuid.Uuid

internal class AdminDesk(
    private val owner: Uuid,
    private val database: TenantDatabase,
    private val tools: Toolbox,
    alarm: (String) -> Unit,
) {
    val policies: PolicyChanges = PolicyChanges(this)
    val assignments: AssignmentChanges = AssignmentChanges(this, alarm)
    val units: UnitChanges = UnitChanges(this)
    val groups: GroupChanges = GroupChanges(this)
    val accounts: AccountChanges = AccountChanges(this, tools)
    val reading: AdminReading = AdminReading(this)

    suspend fun <T> changed(
        operator: Operator,
        block: suspend (PermissionTurn) -> Outcome<T, PermissionRefusal>,
    ): Outcome<T, PermissionRefusal> {
        val written = database.write(owner) {
            takeTurn("permissions.$owner")
            block(turnOf(this, operator))
        }
        return written.mapFailure { PermissionRefusal(PermissionProblem.Unavailable) }.flatMap { outcome -> outcome }
    }

    suspend fun <T> read(
        operator: Operator,
        block: suspend (PermissionTurn) -> Outcome<T, PermissionRefusal>,
    ): Outcome<T, PermissionRefusal> {
        val read = database.read(owner) { block(turnOf(this, operator)) }
        return read.mapFailure { PermissionRefusal(PermissionProblem.Unavailable) }.flatMap { outcome -> outcome }
    }

    private suspend fun turnOf(transaction: Transaction, operator: Operator): PermissionTurn {
        val at = tools.clock.now()
        val rights = RightsReader(transaction, owner)
        val book = rights.book()
        val authority = Authority(
            operator = operator,
            evaluator = book.evaluator,
            grants = rights.grantsOf(operator.subject, at),
            at = at,
        )
        return PermissionTurn(
            transaction = transaction,
            owner = owner,
            operator = operator,
            book = book,
            authority = authority,
            at = at,
            tools = tools,
        )
    }
}
