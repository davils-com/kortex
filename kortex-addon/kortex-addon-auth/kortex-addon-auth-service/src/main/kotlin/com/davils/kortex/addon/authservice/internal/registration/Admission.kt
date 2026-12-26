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

package com.davils.kortex.addon.authservice.internal.registration

import com.davils.kortex.addon.authservice.FieldProblem
import com.davils.kortex.addon.authservice.MessageKind
import com.davils.kortex.addon.authservice.RegistrationMode
import com.davils.kortex.addon.authservice.internal.account.AccountState
import com.davils.kortex.addon.authservice.internal.account.Accounts
import com.davils.kortex.addon.authservice.internal.account.Attributes
import com.davils.kortex.addon.authservice.internal.account.Identifier
import com.davils.kortex.addon.authservice.internal.account.IdentifierKind
import com.davils.kortex.addon.authservice.internal.account.NewAccount
import com.davils.kortex.addon.authservice.internal.audit.Audit
import com.davils.kortex.addon.authservice.internal.audit.AuditEntry
import com.davils.kortex.addon.authservice.internal.login.Guard
import com.davils.kortex.addon.authservice.internal.login.Origin
import com.davils.kortex.addon.authservice.internal.login.Toolbox
import com.davils.kortex.addon.authservice.internal.message.Message
import com.davils.kortex.addon.authservice.internal.message.Messages
import com.davils.kortex.addon.authservice.internal.ticket.Ticket
import com.davils.kortex.addon.authservice.internal.ticket.TicketPurpose
import com.davils.kortex.addon.authservice.internal.ticket.Tickets
import com.davils.kostgres.core.transaction.Transaction
import kotlinx.io.bytestring.ByteString
import kotlin.time.Instant
import kotlin.uuid.Uuid

private const val REGISTERED: String = "account.register"
private const val VERIFIED: String = "account.verify"

internal class Admission(
    private val transaction: Transaction,
    private val tenant: Uuid,
    private val tools: Toolbox,
    private val rules: RegistrationRules,
    private val origin: Origin,
    private val guard: Guard,
) {
    private val at: Instant = tools.clock.now()
    private val accounts = Accounts(transaction, tenant)
    private val tickets = Tickets(transaction, tenant)
    private val messages = Messages(transaction = transaction, tenant = tenant, tools = tools)

    suspend fun admit(draft: Draft): RegistrationResult {
        val taken = taken(draft)
        if (taken.isNotEmpty()) return RegistrationResult.Invalid(fields = taken, password = emptySet())
        val until = draft.email?.let { email -> guard.chargeMessage(transaction, tenant, email.lookup) }
        return until?.let { blocked -> RegistrationResult.Throttled(blocked) } ?: decided(draft)
    }

    suspend fun verify(digest: ByteString): AccountState? {
        val ticket = tickets.redeem(digest = digest, purpose = TicketPurpose.Verify, at = at)
        val account = ticket?.let { found -> verified(found) } ?: return null
        val state = admitted()
        accounts.changeState(account = account, from = setOf(AccountState.Unverified), to = state, at = at)
        audit(action = VERIFIED, state = state, account = account)
        return state
    }

    private suspend fun verified(ticket: Ticket): Uuid? {
        val email = Identifier.of(IdentifierKind.Email, ticket.subject.orEmpty())
        val account = ticket.account
        if (account == null || email == null || accounts.owner(email) != null) return null
        return account.takeIf { accounts.verify(account, email, at) }
    }

    private suspend fun taken(draft: Draft): Map<String, FieldProblem> {
        val name = draft.username?.takeIf { username -> accounts.owner(username) != null }
        val attributes = Attributes(transaction = transaction, tenant = tenant, account = draft.account)
        val taken = listOfNotNull(name).map { found -> found.kind.stored } + attributes.taken(draft.attributes)
        return taken.associateWith { FieldProblem.Taken }
    }

    private suspend fun decided(draft: Draft): RegistrationResult {
        val email = draft.email
        val invited = draft.invitation?.let { digest ->
            tickets.redeem(digest = digest, purpose = TicketPurpose.Invite, at = at)
        }
        val isInvited = invited != null && invited.subject == email?.lookup
        val owned = email?.takeIf { found -> accounts.owner(found) != null }
        val unverified = email?.takeUnless { isInvited }
        val refused = RegistrationResult.NotAllowed.takeIf {
            rules.mode == RegistrationMode.Invitation && !isInvited
        }
        return refused
            ?: owned?.let { found -> reminded(found) }
            ?: unverified?.let { found -> unverified(draft, found) }
            ?: created(draft)
    }

    private suspend fun reminded(email: Identifier): RegistrationResult {
        messages.enqueue(Message(kind = MessageKind.AlreadyRegistered, recipient = email.lookup), at)
        return RegistrationResult.MessageSent
    }

    private suspend fun created(draft: Draft): RegistrationResult {
        val state = admitted()
        add(draft, state)
        draft.email?.let { email -> accounts.verify(draft.account, email, at) }
        return RegistrationResult.Created(state)
    }

    private suspend fun unverified(draft: Draft, email: Identifier): RegistrationResult {
        add(draft, AccountState.Unverified)
        val token = tools.tokens.next()
        val digest = tools.tokens.digestOf(token)
        val ticket = Ticket(purpose = TicketPurpose.Verify, account = draft.account, subject = email.lookup)
        tickets.issue(ticket = ticket, digest = digest, at = at, expiresAt = at + rules.verification)
        val message = Message(kind = MessageKind.VerifyAddress, recipient = email.lookup, token = token)
        messages.enqueue(message, at)
        return RegistrationResult.MessageSent
    }

    private suspend fun add(draft: Draft, state: AccountState) {
        val account = NewAccount(
            id = draft.account,
            state = state,
            identifiers = draft.identifiers,
            password = draft.password,
        )
        accounts.add(account, at)
        Attributes(transaction = transaction, tenant = tenant, account = draft.account).save(draft.attributes, at)
        audit(action = REGISTERED, state = state, account = draft.account)
    }

    private suspend fun audit(action: String, state: AccountState, account: Uuid) {
        val entry = AuditEntry(action = action, outcome = state.stored, account = account, network = origin.network)
        Audit(transaction = transaction, tenant = tenant, ids = tools.ids).add(entry, at)
    }

    private fun admitted(): AccountState =
        AccountState.Waiting.takeIf { rules.mode == RegistrationMode.Approval } ?: AccountState.Active
}
