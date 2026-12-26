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

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.flatMap
import com.davils.kortex.addon.authservice.RegistrationMode
import com.davils.kortex.addon.authservice.internal.account.Accounts
import com.davils.kortex.addon.authservice.internal.account.FoundAccount
import com.davils.kortex.addon.authservice.internal.account.Identifier
import com.davils.kortex.addon.authservice.internal.login.Guard
import com.davils.kortex.addon.authservice.internal.login.Origin
import com.davils.kortex.addon.authservice.internal.login.Step
import com.davils.kortex.addon.authservice.internal.login.Toolbox
import com.davils.kortex.addon.authservice.internal.password.PasswordCheck
import com.davils.kortex.addon.authservice.internal.password.PasswordInspection
import com.davils.kortex.addon.authservice.internal.store.TenantDatabase
import com.davils.kortex.addon.authservice.internal.ticket.TicketPurpose
import com.davils.kortex.addon.authservice.internal.ticket.Tickets
import com.davils.kostgres.core.failure.Condition
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.transaction.Transaction
import com.davils.krypt.core.SecretText
import kotlinx.io.bytestring.ByteString
import kotlin.uuid.Uuid

internal class Registrations(
    private val database: TenantDatabase,
    private val tools: Toolbox,
    private val rules: RegistrationRules,
    private val guard: Guard,
    private val inspection: PasswordInspection,
) {
    private val identifierChecks = IdentifierChecks(rules.identifiers)
    private val fieldChecks = FieldChecks(rules.fields)

    suspend fun register(
        tenant: Uuid,
        request: RegistrationRequest,
        origin: Origin,
    ): Outcome<RegistrationResult, DatabaseFailure> {
        val identifiers = identifierChecks.identifiers(request.identifiers)
        val checked = fieldChecks.check(request.fields)
        val refused = refusalOf(request = request, checked = checked, identifiers = identifiers)
        if (refused != null) return Outcome.Success(refused)
        val charged = database.write(tenant) {
            val step = guard.step(transaction = this, tenant = tenant, account = "", origin = origin)
            guard.chargeNetwork(this, step)
        }
        return charged.flatMap { until ->
            val drafts = Drafts(tools, tenant)
            val stopped = until?.let { blocked -> RegistrationResult.Throttled(blocked) }
                ?: screened(request, identifiers, checked.values)
            val draft = drafts.takeIf { stopped == null }?.draft(request, identifiers, checked.values)
            concluded(tenant = tenant, draft = draft, stopped = stopped, origin = origin)
        }
    }

    private suspend fun concluded(
        tenant: Uuid,
        draft: Draft?,
        stopped: RegistrationResult?,
        origin: Origin,
    ): Outcome<RegistrationResult, DatabaseFailure> {
        if (draft == null) return Outcome.Success(stopped ?: RegistrationResult.Overloaded)
        return admitted(tenant, draft, origin)
    }

    private suspend fun screened(
        request: RegistrationRequest,
        identifiers: List<Identifier>,
        values: List<FieldValue>,
    ): RegistrationResult? {
        val screening = Screening(rules.checks())
        val problems = screening.problems(tenant = request.tenant, identifiers = identifiers, values = values)
            ?: return RegistrationResult.Overloaded
        return RegistrationResult.Invalid(problems, emptySet()).takeIf { problems.isNotEmpty() }
    }

    suspend fun verify(
        tenant: Uuid,
        token: SecretText,
        password: SecretText,
        origin: Origin,
    ): Outcome<VerificationResult, DatabaseFailure> {
        val digest = tools.tokens.digestOrNull(token) ?: return Outcome.Success(VerificationResult.Refused)
        val opened = database.write(tenant) {
            val at = tools.clock.now()
            val ticket = Tickets(this, tenant).peek(digest = digest, purpose = TicketPurpose.Verify, at = at)
            val owner = ticket?.account
            val account = owner?.let { id -> Accounts(this, tenant).get(id) }
            val subject = account?.let { found -> "${found.id}" }.orEmpty()
            val step = guard.step(transaction = this, tenant = tenant, account = subject, origin = origin)
            Triple(step, account, guard.charge(this, step))
        }
        return opened.flatMap { (step, account, until) ->
            until?.let { blocked -> Outcome.Success(VerificationResult.Throttled(blocked)) }
                ?: account?.let { found -> proven(step = step, digest = digest, account = found, password = password) }
                ?: Outcome.Success(VerificationResult.Refused)
        }
    }

    private suspend fun proven(
        step: Step,
        digest: ByteString,
        account: FoundAccount,
        password: SecretText,
    ): Outcome<VerificationResult, DatabaseFailure> {
        val check = tools.passwords.check(password, account.password)
        val refused = VerificationResult.Overloaded.takeIf { check == null }
            ?: VerificationResult.Refused.takeIf { check == PasswordCheck.Wrong }
        if (refused != null) return Outcome.Success(refused)
        return database.write(step.tenant) {
            guard.refund(this, step)
            guard.forgive(this, step)
            val state = admission(step.tenant, step.origin).verify(digest)
            state?.let { found -> VerificationResult.Verified(found) } ?: VerificationResult.Refused
        }
    }

    private fun Transaction.admission(tenant: Uuid, origin: Origin): Admission = Admission(
        transaction = this,
        tenant = tenant,
        tools = tools,
        rules = rules,
        origin = origin,
        guard = guard,
    )

    private suspend fun admitted(
        tenant: Uuid,
        draft: Draft,
        origin: Origin,
    ): Outcome<RegistrationResult, DatabaseFailure> {
        val admit: suspend () -> Outcome<RegistrationResult, DatabaseFailure> = {
            database.write(tenant) { admission(tenant, origin).admit(draft) }
        }
        val outcome = admit()
        val failure = outcome.failureOrNull() as? DatabaseFailure.Server
        val isRaced = failure?.condition == Condition.UniqueViolation
        return outcome.takeUnless { isRaced } ?: admit()
    }

    private suspend fun refusalOf(
        request: RegistrationRequest,
        checked: FieldCheck,
        identifiers: List<Identifier>,
    ): RegistrationResult? {
        val isClosed = rules.mode == RegistrationMode.Closed
        val isUninvited = rules.mode == RegistrationMode.Invitation && request.invitation == null
        val fields = identifierChecks.problems(request.identifiers) + checked.problems
        val weaknesses = inspection.problems(request.password, identifiers.map(Identifier::lookup))
        val invalid = RegistrationResult.Invalid(fields = fields, password = weaknesses)
        return RegistrationResult.NotAllowed.takeIf { isClosed || isUninvited }
            ?: invalid.takeIf { fields.isNotEmpty() || weaknesses.isNotEmpty() }
    }
}
