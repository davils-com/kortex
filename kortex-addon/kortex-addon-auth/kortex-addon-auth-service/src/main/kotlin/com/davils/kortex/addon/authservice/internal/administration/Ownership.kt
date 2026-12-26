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
import com.davils.kortex.addon.authguard.Assurance
import com.davils.kortex.addon.authguard.api.model.AgentsRoleGrant
import com.davils.kortex.addon.authservice.internal.login.Toolbox
import com.davils.kortex.addon.authservice.internal.permission.AdminDesk
import com.davils.kortex.addon.authservice.internal.permission.Assignment
import com.davils.kortex.addon.authservice.internal.permission.AssignmentKind
import com.davils.kortex.addon.authservice.internal.permission.AssignmentState
import com.davils.kortex.addon.authservice.internal.permission.Operator
import com.davils.kortex.addon.authservice.internal.permission.PermissionProblem
import com.davils.kortex.addon.authservice.internal.permission.PermissionRefusal
import com.davils.kortex.addon.authservice.internal.permission.PermissionTurn
import com.davils.kortex.addon.authservice.internal.permission.PlatformRoles
import com.davils.kortex.addon.authservice.internal.ticket.TicketPurpose
import com.davils.kortex.addon.authservice.internal.ticket.Tickets
import com.davils.krypt.core.SecretText

internal class Ownership(
    private val desk: AdminDesk,
    private val tools: Toolbox,
    private val code: SecretText?,
) {
    suspend fun claim(operator: Operator, code: SecretText): Outcome<Unit, PermissionRefusal> =
        desk.changed(operator) { turn ->
            val isStrong = operator.assurance.satisfies(Assurance.Multiple)
            val refusal = PermissionRefusal(PermissionProblem.Weak).takeIf { !isStrong }
                ?: PermissionRefusal(PermissionProblem.NotAllowed).takeIf { !isValid(turn, code) }
            refusal?.let { found -> Outcome.Failure(found) } ?: Outcome.Success(taken(turn))
        }

    private suspend fun isValid(turn: PermissionTurn, told: SecretText): Boolean {
        val digest = tools.tokens.digestOrNull(told)
        val expected = code?.let { known -> tools.tokens.digestOrNull(known) }
        val tickets = Tickets(turn.transaction, turn.owner)
        val ticket = digest?.let { found ->
            tickets.redeem(digest = found, purpose = TicketPurpose.Owner, at = turn.at)
        }
        val isFirst = digest != null && digest == expected && !turn.assignments.hadOwner()
        return ticket != null || isFirst
    }

    private suspend fun taken(turn: PermissionTurn) {
        val assignment = Assignment(
            id = turn.nextId(),
            subject = turn.operator.subject,
            kind = AssignmentKind.Standing,
            state = AssignmentState.Active,
            grant = AgentsRoleGrant(role = PlatformRoles.OWNER),
            reason = "The code of the first owner",
            author = "${turn.operator.subject}",
            at = turn.at,
        )
        turn.assignments.add(assignment)
        turn.record(action = "tenant.own", outcome = "taken", details = mapOf("assignment" to "${assignment.id}"))
    }
}
