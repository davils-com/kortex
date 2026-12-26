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

package com.davils.kortex.addon.authservice.internal.password

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.flatMap
import com.davils.kortex.addon.authservice.MessageKind
import com.davils.kortex.addon.authservice.internal.account.AccountState
import com.davils.kortex.addon.authservice.internal.account.Accounts
import com.davils.kortex.addon.authservice.internal.account.Identifier
import com.davils.kortex.addon.authservice.internal.account.IdentifierKind
import com.davils.kortex.addon.authservice.internal.login.Guard
import com.davils.kortex.addon.authservice.internal.login.Origin
import com.davils.kortex.addon.authservice.internal.login.Step
import com.davils.kortex.addon.authservice.internal.login.Toolbox
import com.davils.kortex.addon.authservice.internal.message.Message
import com.davils.kortex.addon.authservice.internal.message.Messages
import com.davils.kortex.addon.authservice.internal.session.Session
import com.davils.kortex.addon.authservice.internal.store.TenantDatabase
import com.davils.kortex.addon.authservice.internal.ticket.Ticket
import com.davils.kortex.addon.authservice.internal.ticket.TicketPurpose
import com.davils.kortex.addon.authservice.internal.ticket.Tickets
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.transaction.Transaction
import com.davils.krypt.core.SecretText
import kotlinx.io.bytestring.ByteString
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import kotlin.uuid.Uuid

private val lifetime: Duration = 1.hours

internal class PasswordChanges(
    private val database: TenantDatabase,
    private val tools: Toolbox,
    private val guard: Guard,
    private val inspection: PasswordInspection,
) {
    suspend fun request(tenant: Uuid, email: String, origin: Origin): Outcome<PasswordResult, DatabaseFailure> {
        val address = Identifier.of(IdentifierKind.Email, email) ?: return Outcome.Success(PasswordResult.Refused)
        return database.write(tenant) {
            val step = guard.step(transaction = this, tenant = tenant, account = address.lookup, origin = origin)
            requested(step, address)
        }
    }

    private suspend fun Transaction.requested(step: Step, address: Identifier): PasswordResult {
        val until = guard.chargeNetwork(this, step) ?: guard.chargeMessage(this, step.tenant, address.lookup)
        if (until != null) return PasswordResult.Throttled(until)
        val account = Accounts(this, step.tenant).find(address)
        if (account?.state == AccountState.Active) invite(step = step, account = account.id, email = address.lookup)
        return PasswordResult.MessageSent
    }

    suspend fun reset(
        tenant: Uuid,
        token: SecretText,
        password: SecretText,
        origin: Origin,
    ): Outcome<PasswordResult, DatabaseFailure> {
        val digest = tools.tokens.digestOrNull(token) ?: return Outcome.Success(PasswordResult.Refused)
        val opened = database.write(tenant) {
            val step = guard.step(transaction = this, tenant = tenant, account = "", origin = origin)
            val until = guard.chargeNetwork(this, step)
            val ticket = Tickets(this, tenant).peek(digest = digest, purpose = TicketPurpose.Reset, at = step.at)
            val account = ticket?.account
            val names = account?.let { found -> Accounts(this, tenant).lookups(found) }
            Triple(step, names, until)
        }
        return opened.flatMap { (step, names, until) ->
            val refused = refusalOf(until, names, password)
            refused?.let { result -> Outcome.Success(result) } ?: replaced(step, digest, password)
        }
    }

    private suspend fun refusalOf(until: Instant?, names: List<String>?, password: SecretText): PasswordResult? {
        if (until != null) return PasswordResult.Throttled(until)
        return names?.let { known -> invalid(password, known) } ?: PasswordResult.Refused.takeIf { names == null }
    }

    suspend fun change(
        tenant: Uuid,
        session: Session,
        request: PasswordChange,
        origin: Origin,
    ): Outcome<PasswordResult, DatabaseFailure> {
        val opened = database.write(tenant) {
            val subject = "${session.account}"
            val step = guard.step(transaction = this, tenant = tenant, account = subject, origin = origin)
            val until = guard.charge(this, step)
            val accounts = Accounts(this, tenant)
            val change = OpenedChange(
                step = step,
                password = accounts.get(session.account)?.password,
                names = accounts.lookups(session.account),
            )
            change to until
        }
        return opened.flatMap { (change, until) ->
            changed(change = change, until = until, session = session, request = request)
        }
    }

    private suspend fun changed(
        change: OpenedChange,
        until: Instant?,
        session: Session,
        request: PasswordChange,
    ): Outcome<PasswordResult, DatabaseFailure> {
        if (until != null) return Outcome.Success(PasswordResult.Throttled(until))
        val known = change.password
        val check = tools.passwords.check(request.current, known)
        val refused = PasswordResult.Overloaded.takeIf { check == null }
            ?: PasswordResult.Refused.takeIf { check == PasswordCheck.Wrong }
            ?: invalid(request.next, change.names)
        return refused?.let { result -> Outcome.Success(result) }
            ?: rewritten(change = change, session = session, password = request.next)
    }

    private suspend fun rewritten(
        change: OpenedChange,
        session: Session,
        password: SecretText,
    ): Outcome<PasswordResult, DatabaseFailure> {
        val known = change.password
        val stored = tools.passwords.hash(password) ?: return Outcome.Success(PasswordResult.Overloaded)
        return database.write(change.step.tenant) {
            val isHeld = known != null && Accounts(this, change.step.tenant).holds(session.account, known)
            val replacement = replacement(change.step, session.account)
            if (isHeld) replacement.replace(stored, keep = session.id)
            PasswordResult.Changed(device = null).takeIf { isHeld } ?: PasswordResult.Refused
        }
    }

    private suspend fun replaced(
        step: Step,
        digest: ByteString,
        password: SecretText,
    ): Outcome<PasswordResult, DatabaseFailure> {
        val stored = tools.passwords.hash(password) ?: return Outcome.Success(PasswordResult.Overloaded)
        return database.write(step.tenant) { redeemed(step, digest, stored) }
    }

    private suspend fun Transaction.redeemed(step: Step, digest: ByteString, stored: StoredPassword): PasswordResult {
        val tickets = Tickets(this, step.tenant)
        val ticket = tickets.redeem(digest = digest, purpose = TicketPurpose.Reset, at = step.at)
        val account = ticket?.account ?: return PasswordResult.Refused
        val owned = guard.step(transaction = this, tenant = step.tenant, account = "$account", origin = step.origin)
        val replacement = replacement(owned, account)
        replacement.replace(stored, keep = null)
        return PasswordResult.Changed(replacement.device())
    }

    private suspend fun Transaction.invite(step: Step, account: Uuid, email: String) {
        val token = tools.tokens.next()
        val ticket = Ticket(purpose = TicketPurpose.Reset, account = account, subject = email)
        Tickets(this, step.tenant).issue(
            ticket = ticket,
            digest = tools.tokens.digestOf(token),
            at = step.at,
            expiresAt = step.at + lifetime,
        )
        val message = Message(kind = MessageKind.ResetPassword, recipient = email, token = token)
        Messages(transaction = this, tenant = step.tenant, tools = tools).enqueue(message, step.at)
    }

    private fun Transaction.replacement(step: Step, account: Uuid): PasswordReplacement =
        PasswordReplacement(transaction = this, tools = tools, step = step, account = account)

    private suspend fun invalid(password: SecretText, names: List<String>): PasswordResult? {
        val problems = inspection.problems(password, names)
        return PasswordResult.Invalid(problems).takeIf { problems.isNotEmpty() }
    }

    private class OpenedChange(val step: Step, val password: StoredPassword?, val names: List<String>)
}
