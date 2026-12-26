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
import com.davils.kortex.addon.authservice.MessageKind
import com.davils.kortex.addon.authservice.internal.account.AccountState
import com.davils.kortex.addon.authservice.internal.account.Accounts
import com.davils.kortex.addon.authservice.internal.account.Identifier
import com.davils.kortex.addon.authservice.internal.account.IdentifierKind
import com.davils.kortex.addon.authservice.internal.login.Attempts
import com.davils.kortex.addon.authservice.internal.login.Toolbox
import com.davils.kortex.addon.authservice.internal.message.Message
import com.davils.kortex.addon.authservice.internal.message.Messages
import com.davils.kortex.addon.authservice.internal.permission.AdminDesk
import com.davils.kortex.addon.authservice.internal.permission.AdminPermissions
import com.davils.kortex.addon.authservice.internal.permission.AssignmentChecks
import com.davils.kortex.addon.authservice.internal.permission.Operator
import com.davils.kortex.addon.authservice.internal.permission.PermissionProblem
import com.davils.kortex.addon.authservice.internal.permission.PermissionRefusal
import com.davils.kortex.addon.authservice.internal.permission.PermissionTurn
import com.davils.kortex.addon.authservice.internal.permission.Subject
import com.davils.kortex.addon.authservice.internal.permission.SubjectKind
import com.davils.kortex.addon.authservice.internal.permission.answered
import com.davils.kortex.addon.authservice.internal.session.Devices
import com.davils.kortex.addon.authservice.internal.session.SessionRules
import com.davils.kortex.addon.authservice.internal.session.Sessions
import com.davils.kortex.addon.authservice.internal.ticket.Ticket
import com.davils.kortex.addon.authservice.internal.ticket.TicketPurpose
import com.davils.kortex.addon.authservice.internal.ticket.Tickets
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.uuid.Uuid

private const val CHANGED: String = "account.state"
private const val REMOVED: String = "removed"
private val invitation: Duration = 7.days

internal class AccountChanges(private val desk: AdminDesk, private val tools: Toolbox) {
    suspend fun invite(operator: Operator, email: String): Outcome<Unit, PermissionRefusal> =
        desk.changed(operator) { turn ->
            val address = Identifier.of(IdentifierKind.Email, email)
            val owner = address?.let { found -> Accounts(turn.transaction, turn.owner).owner(found) }
            val refusal = turn.refusal(AdminPermissions.ACCOUNTS_WRITE)
                ?: PermissionRefusal(PermissionProblem.Invalid, listOf("email")).takeIf { address == null }
                ?: PermissionRefusal(PermissionProblem.Taken).takeIf { owner != null }
            answered(refusal) {
                address?.let { found -> invited(turn, found) }
                turn.record(action = "account.invite", outcome = "sent", details = emptyMap())
            }
        }

    suspend fun allow(operator: Operator, account: Uuid): Outcome<Unit, PermissionRefusal> =
        changed(operator, account) { turn ->
            val from = setOf(AccountState.Waiting, AccountState.Disabled)
            moved(turn = turn, account = account, from = from, to = AccountState.Active)
        }

    suspend fun block(operator: Operator, account: Uuid): Outcome<Unit, PermissionRefusal> =
        changed(operator, account, isClosing = true) { turn ->
            val from = AccountState.entries.toSet() - AccountState.Disabled
            closed(turn, account)
            moved(turn = turn, account = account, from = from, to = AccountState.Disabled)
        }

    suspend fun signOut(operator: Operator, account: Uuid): Outcome<Unit, PermissionRefusal> =
        changed(operator, account) { turn ->
            closed(turn, account)
            recorded(turn = turn, action = "session.end", outcome = "all", account = account)
        }

    suspend fun resetFactors(operator: Operator, account: Uuid): Outcome<Unit, PermissionRefusal> =
        changed(operator, account) { turn ->
            closed(turn, account)
            AccountDirectory(turn.transaction, turn.owner).removeFactors(account)
            val address = Accounts(turn.transaction, turn.owner).email(account)
            address?.let { found -> send(turn, Message(kind = MessageKind.FactorRemoved, recipient = found)) }
            recorded(turn = turn, action = "factor.reset", outcome = REMOVED, account = account)
        }

    suspend fun remove(operator: Operator, account: Uuid): Outcome<Unit, PermissionRefusal> =
        changed(operator, account, isClosing = true) { turn ->
            closed(turn, account)
            val _ = AccountDirectory(turn.transaction, turn.owner).remove(account)
            recorded(turn = turn, action = "account.remove", outcome = REMOVED, account = account)
        }

    suspend fun leave(operator: Operator): Outcome<Unit, PermissionRefusal> = desk.changed(operator) { turn ->
        val account = operator.account
        val refusal = lastOwner(turn, account)
        answered(refusal) {
            closed(turn, account)
            val _ = AccountDirectory(turn.transaction, turn.owner).remove(account)
            recorded(turn = turn, action = "account.remove", outcome = "left", account = account)
        }
    }

    private suspend fun changed(
        operator: Operator,
        account: Uuid,
        isClosing: Boolean = false,
        change: suspend (PermissionTurn) -> Unit,
    ): Outcome<Unit, PermissionRefusal> = desk.changed(operator) { turn ->
        val isKnown = Accounts(turn.transaction, turn.owner).get(account) != null
        val refusal = turn.refusal(AdminPermissions.ACCOUNTS_WRITE)
            ?: PermissionRefusal(PermissionProblem.Unknown).takeIf { !isKnown }
            ?: PermissionRefusal(PermissionProblem.Own).takeIf { account == operator.account }
            ?: outranked(turn, account)
            ?: lastOwner(turn, account).takeIf { isClosing }
        answered(refusal) { change(turn) }
    }

    private suspend fun outranked(turn: PermissionTurn, account: Uuid): PermissionRefusal? {
        val checks = AssignmentChecks(turn)
        val held = turn.assignments.heldBy(Subject(SubjectKind.User, "$account"), turn.at)
        return held.firstNotNullOfOrNull { assignment -> checks.beyond(assignment.grant) }
    }

    private suspend fun lastOwner(turn: PermissionTurn, account: Uuid): PermissionRefusal? {
        val isLast = turn.assignments.isOwner(account) && turn.assignments.owners(exceptAccount = account) == 0
        return PermissionRefusal(PermissionProblem.LastOwner).takeIf { isLast }
    }

    private suspend fun invited(turn: PermissionTurn, address: Identifier) {
        val token = tools.tokens.next()
        val digest = tools.tokens.digestOf(token)
        val ticket = Ticket(purpose = TicketPurpose.Invite, account = null, subject = address.lookup)
        val tickets = Tickets(turn.transaction, turn.owner)
        tickets.issue(ticket = ticket, digest = digest, at = turn.at, expiresAt = turn.at + invitation)
        send(turn, Message(kind = MessageKind.Invitation, recipient = address.lookup, token = token))
    }

    private suspend fun send(turn: PermissionTurn, message: Message) {
        val messages = Messages(transaction = turn.transaction, tenant = turn.owner, tools = tools)
        messages.enqueue(message, turn.at)
    }

    private suspend fun moved(turn: PermissionTurn, account: Uuid, from: Set<AccountState>, to: AccountState) {
        val accounts = Accounts(turn.transaction, turn.owner)
        val _ = accounts.changeState(account = account, from = from, to = to, at = turn.at)
        recorded(turn = turn, action = CHANGED, outcome = to.stored, account = account)
    }

    private suspend fun closed(turn: PermissionTurn, account: Uuid) {
        val transaction = turn.transaction
        Attempts(transaction, turn.owner).abandon(account)
        TicketPurpose.entries.forEach { purpose -> Tickets(transaction, turn.owner).revoke(account, purpose) }
        val sessions = Sessions(transaction = transaction, tenant = turn.owner, rules = SessionRules())
        sessions.endAll(account = account, except = null, at = turn.at)
        Devices(transaction = transaction, tenant = turn.owner, account = account).forget(except = null)
    }

    private suspend fun recorded(turn: PermissionTurn, action: String, outcome: String, account: Uuid) {
        turn.record(action = action, outcome = outcome, details = mapOf("account" to "$account"))
    }
}
