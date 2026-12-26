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

package com.davils.kortex.addon.authservice.internal.enrollment

import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.addon.authguard.Assurance
import com.davils.kortex.addon.authservice.MessageKind
import com.davils.kortex.addon.authservice.TotpDigest
import com.davils.kortex.addon.authservice.internal.account.Accounts
import com.davils.kortex.addon.authservice.internal.factor.Authenticator
import com.davils.kortex.addon.authservice.internal.factor.Factors
import com.davils.kortex.addon.authservice.internal.factor.Method
import com.davils.kortex.addon.authservice.internal.login.Attempt
import com.davils.kortex.addon.authservice.internal.login.AttemptPurpose
import com.davils.kortex.addon.authservice.internal.login.Attempts
import com.davils.kortex.addon.authservice.internal.login.FactorChecks
import com.davils.kortex.addon.authservice.internal.login.Guard
import com.davils.kortex.addon.authservice.internal.login.LoginRules
import com.davils.kortex.addon.authservice.internal.login.Openings
import com.davils.kortex.addon.authservice.internal.login.Origin
import com.davils.kortex.addon.authservice.internal.login.Records
import com.davils.kortex.addon.authservice.internal.login.SignIns
import com.davils.kortex.addon.authservice.internal.login.Toolbox
import com.davils.kortex.addon.authservice.internal.passkey.PasskeyChecks
import com.davils.kortex.addon.authservice.internal.passkey.Passkeys
import com.davils.kortex.addon.authservice.internal.secret.Base32
import com.davils.kortex.addon.authservice.internal.session.Session
import com.davils.kortex.addon.authservice.internal.store.TenantDatabase
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.transaction.Transaction
import com.davils.krypt.core.SecretText
import kotlinx.io.bytestring.ByteString
import kotlin.uuid.Uuid

private const val ENROLLED: String = "factor.enroll"
private const val REMOVED: String = "factor.remove"
private const val RENEWED: String = "factor.recovery"
private const val SHA1_BYTES: Int = 20
private const val SHA256_BYTES: Int = 32
private const val MOST_AUTHENTICATORS: Int = 5
private const val MOST_PASSKEYS: Int = 20
private const val RECOVERY_CODES: Int = 10
private const val LONGEST_LABEL: Int = 100

internal class Enrollments(
    private val database: TenantDatabase,
    private val tools: Toolbox,
    private val rules: LoginRules,
) {
    private val guard = Guard(tools, rules)
    private val checks = FactorChecks(tools, rules.party)
    private val passkeyChecks = PasskeyChecks(tools.crypto, rules.party)
    private val openings = Openings(tools, rules)
    private val signIns = SignIns(tools = tools, rules = rules, guard = guard)

    suspend fun beginTotp(
        tenant: Uuid,
        holder: Holder,
        label: String,
        origin: Origin,
    ): Outcome<EnrollmentResult, DatabaseFailure> = entered(tenant, holder, origin) { enrollee ->
        val named = labelOf(label)
        val isFull = enrollee.factors.authenticators(isConfirmed = true).size >= MOST_AUTHENTICATORS
        EnrollmentResult.TooMany.takeIf { isFull }
            ?: named?.let { text -> offeredTotp(enrollee, text) }
            ?: EnrollmentResult.Refused
    }

    suspend fun confirmTotp(
        tenant: Uuid,
        holder: Holder,
        code: String,
        origin: Origin,
    ): Outcome<EnrollmentResult, DatabaseFailure> = entered(tenant, holder, origin) { enrollee ->
        val until = guard.charge(this, enrollee.step)
        val pending = enrollee.factors.authenticators(isConfirmed = false).firstOrNull()
        val authenticator = pending.takeIf { until == null }
        val matching = authenticator?.let { found ->
            checks.matching(
                step = enrollee.step,
                account = enrollee.account,
                authenticator = found,
                code = code,
            )
        }
        val isOpen = matching != null && isFinished(enrollee)
        val isUsed = isOpen &&
            enrollee.factors.use(
                authenticator = authenticator.id,
                step = matching,
                at = enrollee.step.at,
            )
        until?.let { blocked -> EnrollmentResult.Throttled(blocked) }
            ?: enrollee.takeIf { isUsed }?.let { found -> enrolled(found, Method.Totp) }
            ?: EnrollmentResult.Refused
    }

    suspend fun beginPasskey(
        tenant: Uuid,
        holder: Holder,
        origin: Origin,
    ): Outcome<EnrollmentResult, DatabaseFailure> = entered(tenant, holder, origin) { enrollee ->
        val opening = openings.open(
            transaction = this,
            step = enrollee.step,
            account = enrollee.account,
            purpose = AttemptPurpose.EnrollPasskey,
            proven = emptySet(),
        )
        val offer = EnrollmentResult.PasskeyOffered(
            token = opening.token,
            user = ByteString(enrollee.account.toByteArray()),
            name = Accounts(this, tenant).name(enrollee.account),
            request = opening.passkey,
            expiresAt = opening.expiresAt,
        )
        offer.takeIf { opening.passkey.credentials.size < MOST_PASSKEYS } ?: EnrollmentResult.TooMany
    }

    suspend fun confirmPasskey(
        tenant: Uuid,
        holder: Holder,
        created: CreatedPasskey,
        origin: Origin,
    ): Outcome<EnrollmentResult, DatabaseFailure> = entered(tenant, holder, origin) { enrollee ->
        val isAdded = isAdded(enrollee, created)
        enrollee.takeIf { isAdded }?.let { found -> enrolled(found, Method.Passkey) } ?: EnrollmentResult.Refused
    }

    private suspend fun Transaction.isAdded(enrollee: Enrollee, created: CreatedPasskey): Boolean {
        val attempt = taken(enrollee, created.token)
        val passkey = attempt?.let { found -> passkeyChecks.created(created.creation, found.challenge) }
        val label = labelOf(created.label)
        if (passkey == null || label == null) return false
        val tenant = enrollee.step.tenant
        val isOpen = Attempts(this, tenant).finish(attempt.digest) && isFinished(enrollee)
        val store = Passkeys(this, tenant)
        return isOpen && store.add(account = enrollee.account, passkey = passkey, label = label, at = enrollee.step.at)
    }

    suspend fun remove(
        tenant: Uuid,
        holder: Holder.Signed,
        factor: EnrolledFactor,
        origin: Origin,
    ): Outcome<EnrollmentResult, DatabaseFailure> = entered(tenant, holder, origin) { enrollee ->
        val passkeys = Passkeys(this, tenant)
        val authenticators = enrollee.factors.authenticators(isConfirmed = true)
        val count = authenticators.size + passkeys.credentials(enrollee.account).size
        val isKept = rules.isSecondFactorRequired && count == 1
        val totp = factor.takeUnless { isKept } as? EnrolledFactor.Totp
        val key = factor.takeUnless { isKept } as? EnrolledFactor.Key
        val isTotpRemoved = totp?.let { found -> enrollee.factors.remove(found.id) } ?: false
        val isKeyRemoved = key?.let { found -> passkeys.remove(enrollee.account, found.credential) } ?: false
        val isRemoved = isTotpRemoved || isKeyRemoved
        if (isRemoved) removed(enrollee)
        EnrollmentResult.LastFactor.takeIf { isKept }
            ?: EnrollmentResult.Removed.takeIf { isRemoved }
            ?: EnrollmentResult.Refused
    }

    suspend fun renewRecovery(
        tenant: Uuid,
        holder: Holder.Signed,
        origin: Origin,
    ): Outcome<EnrollmentResult, DatabaseFailure> = entered(tenant, holder, origin) { enrollee ->
        val isUseful = enrollee.offered.isNotEmpty()
        val codes = enrollee.takeIf { isUseful }?.let { found -> recoveryCodes(found) }
        if (codes != null) record(enrollee = enrollee, action = RENEWED, outcome = "renewed")
        codes?.let { found -> EnrollmentResult.Enrolled(found, signedIn = null) } ?: EnrollmentResult.Refused
    }

    private suspend fun entered(
        tenant: Uuid,
        holder: Holder,
        origin: Origin,
        block: suspend Transaction.(Enrollee) -> EnrollmentResult,
    ): Outcome<EnrollmentResult, DatabaseFailure> = database.write(tenant) {
        val session = (holder as? Holder.Signed)?.session
        val attempt = (holder as? Holder.Pending)?.let { pending -> attemptOf(tenant, pending.token) }
        val enrollee = enrolleeOf(tenant = tenant, session = session, attempt = attempt, origin = origin)
        admitted(enrollee, session, block)
    }

    private suspend fun Transaction.enrolleeOf(
        tenant: Uuid,
        session: Session?,
        attempt: Attempt?,
        origin: Origin,
    ): Enrollee? {
        val owner = session?.account ?: attempt?.account ?: return null
        val factors = Factors(transaction = this, tenant = tenant, account = owner)
        return Enrollee(
            account = owner,
            step = guard.step(transaction = this, tenant = tenant, account = "$owner", origin = origin),
            factors = factors,
            offered = factors.methods(),
            attempt = attempt,
        )
    }

    private suspend fun Transaction.admitted(
        enrollee: Enrollee?,
        session: Session?,
        block: suspend Transaction.(Enrollee) -> EnrollmentResult,
    ): EnrollmentResult {
        if (enrollee == null) return EnrollmentResult.Refused
        val isFresh = session == null || enrollee.step.at - session.authenticatedAt <= rules.freshness
        val isStrong = session != null && session.assurance != Assurance.Single
        val isAllowed = isFresh && (isStrong || enrollee.offered.isEmpty())
        val refusal = EnrollmentResult.StepUpNeeded.takeUnless { isAllowed }
        return refusal ?: block(enrollee)
    }

    private suspend fun Transaction.offeredTotp(enrollee: Enrollee, label: String): EnrollmentResult {
        val length = when (rules.totp) {
            TotpDigest.Sha1 -> SHA1_BYTES
            TotpDigest.Sha256 -> SHA256_BYTES
        }
        val random = tools.crypto.environment.random
        val secret = random.bytes(length)
        val id = tools.ids.next()
        val purpose = Authenticator.purpose(tenant = enrollee.step.tenant, account = enrollee.account, id = id)
        val authenticator = Authenticator(
            id = id,
            sealed = tools.sealing.seal(ByteString(secret), purpose),
            digest = rules.totp,
            lastStep = null,
        )
        enrollee.factors.removePending()
        enrollee.factors.add(authenticator = authenticator, label = label, at = enrollee.step.at)
        val text = SecretText.of(Base32.encode(secret))
        secret.fill(0)
        val name = Accounts(this, enrollee.step.tenant).name(enrollee.account)
        return EnrollmentResult.TotpOffered(id = id, name = name, secret = text, digest = rules.totp)
    }

    private suspend fun Transaction.enrolled(enrollee: Enrollee, method: Method): EnrollmentResult {
        val step = enrollee.step
        guard.refund(this, step)
        guard.forgive(this, step)
        val uncovered = enrollee.takeIf { Method.Recovery !in enrollee.offered }
        val codes = uncovered?.let { found -> recoveryCodes(found) }
        record(enrollee = enrollee, action = ENROLLED, outcome = method.reference)
        val records = Records(transaction = this, tools = tools, step = step)
        records.notify(enrollee.account, MessageKind.FactorAdded)
        val signedIn = enrollee.attempt?.let { attempt ->
            val methods = attempt.methods + method
            signIns.signIn(transaction = this, step = step, account = enrollee.account, methods = methods)
        }
        return EnrollmentResult.Enrolled(codes.orEmpty(), signedIn)
    }

    private suspend fun Transaction.removed(enrollee: Enrollee) {
        if (enrollee.factors.methods().isEmpty()) enrollee.factors.removeRecovery()
        record(enrollee = enrollee, action = REMOVED, outcome = "removed")
        val records = Records(transaction = this, tools = tools, step = enrollee.step)
        records.notify(enrollee.account, MessageKind.FactorRemoved)
    }

    private suspend fun Transaction.record(enrollee: Enrollee, action: String, outcome: String) {
        val records = Records(transaction = this, tools = tools, step = enrollee.step)
        records.audit(action = action, outcome = outcome, account = enrollee.account)
    }

    private suspend fun recoveryCodes(enrollee: Enrollee): List<String> {
        val codes = tools.recovery.next(RECOVERY_CODES)
        val pepper = tools.peppers().current
        val digests = codes.mapNotNull { code ->
            tools.recovery.digestOrNull(code = code, account = "${enrollee.account}", pepper = pepper)
        }
        enrollee.factors.replaceRecovery(digests, pepper.id)
        return codes
    }

    private suspend fun Transaction.isFinished(enrollee: Enrollee): Boolean {
        val attempt = enrollee.attempt ?: return true
        return Attempts(this, enrollee.step.tenant).finish(attempt.digest)
    }

    private suspend fun Transaction.attemptOf(tenant: Uuid, token: SecretText): Attempt? {
        val digest = tools.tokens.digestOrNull(token) ?: return null
        val attempts = Attempts(this, tenant)
        return attempts.peek(digest = digest, purpose = AttemptPurpose.Login, at = tools.clock.now())
    }

    private suspend fun Transaction.taken(enrollee: Enrollee, token: SecretText): Attempt? {
        val digest = tools.tokens.digestOrNull(token) ?: return null
        val attempts = Attempts(this, enrollee.step.tenant)
        val taken = attempts.take(digest = digest, purpose = AttemptPurpose.EnrollPasskey, at = enrollee.step.at)
        return taken.takeIf { taken?.account == enrollee.account }
    }

    private fun labelOf(text: String): String? {
        val label = text.trim()
        val isPrintable = label.none(Char::isISOControl)
        return label.takeIf { isPrintable && label.length in 1..LONGEST_LABEL }
    }
}
