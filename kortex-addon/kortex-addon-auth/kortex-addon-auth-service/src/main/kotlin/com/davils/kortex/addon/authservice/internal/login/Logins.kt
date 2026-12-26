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

package com.davils.kortex.addon.authservice.internal.login

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.flatMap
import com.davils.kortex.addon.authservice.internal.account.AccountState
import com.davils.kortex.addon.authservice.internal.account.Accounts
import com.davils.kortex.addon.authservice.internal.account.FoundAccount
import com.davils.kortex.addon.authservice.internal.account.Identifier
import com.davils.kortex.addon.authservice.internal.factor.Factors
import com.davils.kortex.addon.authservice.internal.factor.Method
import com.davils.kortex.addon.authservice.internal.passkey.Passkeys
import com.davils.kortex.addon.authservice.internal.password.PasswordCheck
import com.davils.kortex.addon.authservice.internal.store.TenantDatabase
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.transaction.Transaction
import com.davils.krypt.core.SecretText
import kotlinx.io.bytestring.ByteString
import kotlin.time.Instant
import kotlin.uuid.Uuid

private const val FIRST_STEP: String = "login.password"
private const val FACTOR_LOGIN: String = "login.factor"

internal class Logins(
    private val database: TenantDatabase,
    private val tools: Toolbox,
    private val rules: LoginRules,
) {
    private val guard = Guard(tools, rules)
    private val checks = FactorChecks(tools, rules.party)
    private val signIns = SignIns(tools = tools, rules = rules, guard = guard)
    private val openings = Openings(tools, rules)

    suspend fun start(
        tenant: Uuid,
        name: String,
        password: SecretText,
        origin: Origin,
    ): Outcome<LoginResult, DatabaseFailure> {
        val identifier = Identifier.guess(name)
        val opened = database.write(tenant) {
            val account = identifier?.let { known -> Accounts(this, tenant).find(known) }
            val subject = subjectOf(identifier, account)
            val step = guard.step(transaction = this, tenant = tenant, account = subject, origin = origin)
            Triple(step, account, guard.charge(this, step))
        }
        return opened.flatMap { (step, account, until) ->
            checked(step = step, until = until, account = account, password = password)
        }
    }

    suspend fun startWithPasskey(tenant: Uuid, origin: Origin): Outcome<LoginResult, DatabaseFailure> =
        database.write(tenant) {
            val step = guard.step(transaction = this, tenant = tenant, account = "", origin = origin)
            openedForAnyone(step, guard.chargeNetwork(this, step))
        }

    suspend fun confirm(
        tenant: Uuid,
        token: SecretText,
        factor: PresentedFactor,
        origin: Origin,
    ): Outcome<LoginResult, DatabaseFailure> {
        val digest = tools.tokens.digestOrNull(token) ?: return Outcome.Success(LoginResult.Refused)
        return database.write(tenant) {
            taken(tenant = tenant, digest = digest, factor = factor, origin = origin)
        }
    }

    private fun subjectOf(identifier: Identifier?, account: FoundAccount?): String {
        if (account != null) return "${account.id}"
        return identifier?.lookup.orEmpty()
    }

    private suspend fun Transaction.taken(
        tenant: Uuid,
        digest: ByteString,
        factor: PresentedFactor,
        origin: Origin,
    ): LoginResult {
        val attempts = Attempts(this, tenant)
        val attempt = attempts.take(digest = digest, purpose = AttemptPurpose.Login, at = tools.clock.now())
        val account = attempt?.let { found -> found.account ?: owner(tenant, factor) }
        if (account == null) return LoginResult.Refused
        val step = guard.step(transaction = this, tenant = tenant, account = "$account", origin = origin)
        return confirmed(step = step, attempt = attempt, account = account, factor = factor)
    }

    private suspend fun Transaction.openedForAnyone(step: Step, until: Instant?): LoginResult {
        if (until != null) return LoginResult.Throttled(until)
        val opening = openings.open(
            transaction = this,
            step = step,
            account = null,
            purpose = AttemptPurpose.Login,
            proven = emptySet(),
        )
        return opening.factorNeeded(setOf(Method.Passkey))
    }

    private suspend fun Transaction.owner(tenant: Uuid, factor: PresentedFactor): Uuid? {
        val assertion = (factor as? PresentedFactor.Key)?.assertion
        if (assertion?.user == null) return null
        val stored = Passkeys(this, tenant).find(assertion.credential)
        return stored?.let { found -> active(tenant, found.account) }
    }

    private suspend fun Transaction.active(tenant: Uuid, id: Uuid): Uuid? {
        val account = Accounts(this, tenant).get(id)
        return id.takeIf { account?.state == AccountState.Active }
    }

    private suspend fun Transaction.confirmed(
        step: Step,
        attempt: Attempt,
        account: Uuid,
        factor: PresentedFactor,
    ): LoginResult {
        val until = guard.charge(this, step)
        if (until != null) return LoginResult.Throttled(until)
        val isRight = checks.check(
            transaction = this,
            step = step,
            account = account,
            attempt = attempt,
            factor = factor,
        )
        val isTaken = isRight && Attempts(this, step.tenant).finish(attempt.digest)
        if (isTaken) guard.refund(this, step)
        val methods = attempt.methods + factor.method
        val result = LoginResult.Refused.takeUnless { isTaken }
            ?: signIns.signIn(transaction = this, step = step, account = account, methods = methods)
        audit(step = step, action = FACTOR_LOGIN, result = result, account = account)
        return result
    }

    private suspend fun checked(
        step: Step,
        until: Instant?,
        account: FoundAccount?,
        password: SecretText,
    ): Outcome<LoginResult, DatabaseFailure> {
        if (until != null) return Outcome.Success(LoginResult.Throttled(until))
        val check = tools.passwords.check(password, account?.password)
        return decided(step = step, account = account, password = password, check = check)
    }

    private suspend fun decided(
        step: Step,
        account: FoundAccount?,
        password: SecretText,
        check: PasswordCheck?,
    ): Outcome<LoginResult, DatabaseFailure> {
        if (check == null) return Outcome.Success(LoginResult.Overloaded)
        val outdated = password.takeIf { check == PasswordCheck.Outdated }
        return answered(step = step, account = account, isWrong = check == PasswordCheck.Wrong, outdated = outdated)
    }

    private suspend fun answered(
        step: Step,
        account: FoundAccount?,
        isWrong: Boolean,
        outdated: SecretText?,
    ): Outcome<LoginResult, DatabaseFailure> {
        if (account == null || isWrong) return refused(step, account?.id)
        return proceeded(step = step, account = account, outdated = outdated)
    }

    private suspend fun refused(step: Step, account: Uuid?): Outcome<LoginResult, DatabaseFailure> =
        database.write(step.tenant) {
            audit(step = step, action = FIRST_STEP, result = LoginResult.Refused, account = account)
            LoginResult.Refused
        }

    private suspend fun proceeded(
        step: Step,
        account: FoundAccount,
        outdated: SecretText?,
    ): Outcome<LoginResult, DatabaseFailure> {
        val stored = outdated?.let { password -> tools.passwords.hash(password) }
        return database.write(step.tenant) {
            val accounts = Accounts(this, step.tenant)
            val known = account.password
            val isHeld = known != null && accounts.holds(account.id, known)
            if (isHeld && stored != null) {
                accounts.changePassword(account = account.id, password = stored, at = step.at)
            }
            if (isHeld) guard.refund(this, step)
            val result = LoginResult.Refused.takeUnless { isHeld } ?: admitted(step, account)
            audit(step = step, action = FIRST_STEP, result = result, account = account.id)
            result
        }
    }

    private suspend fun Transaction.admitted(step: Step, account: FoundAccount): LoginResult {
        if (account.state != AccountState.Active) return LoginResult.NotActive(account.state)
        return admittedActive(step, account)
    }

    private suspend fun Transaction.admittedActive(step: Step, account: FoundAccount): LoginResult {
        val offered = Factors(transaction = this, tenant = step.tenant, account = account.id).methods()
        val proven = setOf(Method.Password)
        val isEnough = offered.isEmpty() && !rules.isSecondFactorRequired
        if (isEnough) return signIns.signIn(transaction = this, step = step, account = account.id, methods = proven)
        return begun(step = step, account = account.id, offered = offered)
    }

    private suspend fun Transaction.begun(step: Step, account: Uuid, offered: Set<Method>): LoginResult {
        val opening = openings.open(
            transaction = this,
            step = step,
            account = account,
            purpose = AttemptPurpose.Login,
            proven = setOf(Method.Password),
        )
        return LoginResult.EnrollmentNeeded(opening.token, opening.expiresAt).takeIf { offered.isEmpty() }
            ?: opening.factorNeeded(offered)
    }

    private suspend fun Transaction.audit(step: Step, action: String, result: LoginResult, account: Uuid?) {
        val records = Records(transaction = this, tools = tools, step = step)
        records.audit(action = action, outcome = result.outcome, account = account)
    }
}
