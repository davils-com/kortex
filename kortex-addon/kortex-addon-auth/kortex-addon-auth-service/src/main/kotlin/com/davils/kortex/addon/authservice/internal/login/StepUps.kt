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
import com.davils.kortex.addon.authguard.Assurance
import com.davils.kortex.addon.authservice.internal.account.Accounts
import com.davils.kortex.addon.authservice.internal.factor.Factors
import com.davils.kortex.addon.authservice.internal.factor.Method
import com.davils.kortex.addon.authservice.internal.password.PasswordCheck
import com.davils.kortex.addon.authservice.internal.password.StoredPassword
import com.davils.kortex.addon.authservice.internal.session.Session
import com.davils.kortex.addon.authservice.internal.session.Sessions
import com.davils.kortex.addon.authservice.internal.store.TenantDatabase
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.transaction.Transaction
import com.davils.krypt.core.SecretText
import kotlin.uuid.Uuid

private const val STEP_UP: String = "login.step-up"

internal class StepUps(
    private val database: TenantDatabase,
    private val tools: Toolbox,
    private val rules: LoginRules,
) {
    private val guard = Guard(tools, rules)
    private val checks = FactorChecks(tools, rules.party)
    private val openings = Openings(tools, rules)

    suspend fun begin(
        tenant: Uuid,
        session: Session,
        origin: Origin,
    ): Outcome<LoginResult.FactorNeeded, DatabaseFailure> = database.write(tenant) {
        val step = stepOf(tenant, session, origin)
        val offered = Factors(transaction = this, tenant = tenant, account = session.account).methods()
        val opening = openings.open(
            transaction = this,
            step = step,
            account = session.account,
            purpose = AttemptPurpose.StepUp,
            proven = session.methods,
        )
        opening.factorNeeded(offered.ifEmpty { setOf(Method.Password) })
    }

    suspend fun confirm(
        tenant: Uuid,
        session: Session,
        token: SecretText,
        factor: PresentedFactor,
        origin: Origin,
    ): Outcome<StepUpResult, DatabaseFailure> {
        val digest = tools.tokens.digestOrNull(token) ?: return Outcome.Success(StepUpResult.Refused)
        return database.write(tenant) {
            val step = stepOf(tenant, session, origin)
            val attempts = Attempts(this, tenant)
            val taken = attempts.take(digest = digest, purpose = AttemptPurpose.StepUp, at = step.at)
            val attempt = taken.takeIf { taken?.account == session.account }
            val until = guard.charge(this, step)
            val open = attempt.takeIf { until == null }
            val isRight = open != null &&
                checks.check(
                    transaction = this,
                    step = step,
                    account = session.account,
                    attempt = open,
                    factor = factor,
                )
            val isTaken = isRight && attempts.finish(digest)
            until?.let { blocked -> StepUpResult.Throttled(blocked) }
                ?: raised(step = step, session = session, method = factor.method, isRight = isTaken)
        }
    }

    suspend fun confirmPassword(
        tenant: Uuid,
        session: Session,
        password: SecretText,
        origin: Origin,
    ): Outcome<StepUpResult, DatabaseFailure> {
        val opened = database.write(tenant) {
            val step = stepOf(tenant, session, origin)
            val offered = Factors(transaction = this, tenant = tenant, account = session.account).methods()
            val accounts = Accounts(this, tenant).takeIf { offered.isEmpty() }
            val account = accounts?.get(session.account)
            Triple(step, account, guard.charge(this, step))
        }
        return opened.flatMap { (step, account, until) ->
            val refused = until?.let { blocked -> StepUpResult.Throttled(blocked) }
                ?: StepUpResult.Refused.takeIf { account == null }
            refused?.let { result -> Outcome.Success(result) }
                ?: checked(step = step, session = session, known = account?.password, password = password)
        }
    }

    private suspend fun checked(
        step: Step,
        session: Session,
        known: StoredPassword?,
        password: SecretText,
    ): Outcome<StepUpResult, DatabaseFailure> {
        val check = tools.passwords.check(password, known)
            ?: return Outcome.Success(StepUpResult.Overloaded)
        val right = known.takeIf { check != PasswordCheck.Wrong }
        return database.write(step.tenant) {
            val isRight = right != null && Accounts(this, step.tenant).holds(session.account, right)
            raised(step = step, session = session, method = Method.Password, isRight = isRight)
        }
    }

    private suspend fun Transaction.raised(
        step: Step,
        session: Session,
        method: Method,
        isRight: Boolean,
    ): StepUpResult {
        val methods = session.methods + method
        val strongest = Assurance.PhishingResistant.takeIf { method == Method.Passkey }
        val multiple = Assurance.Multiple.takeIf { methods.size > 1 }
        val assurance = strongest ?: multiple ?: Assurance.Single
        val sessions = Sessions(transaction = this, tenant = step.tenant, rules = rules.session)
        val raised = session.takeIf { isRight }?.let { current ->
            sessions.raise(session = current, methods = methods, assurance = assurance, at = step.at)
        }
        if (raised != null) guard.refund(this, step)
        if (raised != null) guard.forgive(this, step)
        val outcome = "raised".takeIf { raised != null } ?: "refused"
        val records = Records(transaction = this, tools = tools, step = step)
        records.audit(action = STEP_UP, outcome = outcome, account = session.account)
        return raised?.let { found -> StepUpResult.Raised(found) } ?: StepUpResult.Refused
    }

    private suspend fun Transaction.stepOf(tenant: Uuid, session: Session, origin: Origin): Step =
        guard.step(transaction = this, tenant = tenant, account = "${session.account}", origin = origin)
}
