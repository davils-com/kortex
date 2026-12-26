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

import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.addon.authservice.internal.factor.Authenticator
import com.davils.kortex.addon.authservice.internal.factor.Factors
import com.davils.kortex.addon.authservice.internal.factor.Method
import com.davils.kortex.addon.authservice.internal.factor.Totp
import com.davils.kortex.addon.authservice.internal.passkey.PasskeyAssertion
import com.davils.kortex.addon.authservice.internal.passkey.PasskeyChecks
import com.davils.kortex.addon.authservice.internal.passkey.Passkeys
import com.davils.kortex.addon.authservice.internal.passkey.RelyingParty
import com.davils.kostgres.core.transaction.Transaction
import com.davils.krypt.core.SecretBytes
import kotlinx.io.bytestring.ByteString
import kotlin.time.Instant
import kotlin.uuid.Uuid

internal class FactorChecks(private val tools: Toolbox, party: RelyingParty) {
    private val passkeys = PasskeyChecks(tools.crypto, party)

    suspend fun check(
        transaction: Transaction,
        step: Step,
        account: Uuid,
        attempt: Attempt,
        factor: PresentedFactor,
    ): Boolean {
        val factors = Factors(transaction = transaction, tenant = step.tenant, account = account)
        val store = Passkeys(transaction, step.tenant)
        val code = factor as? PresentedFactor.Code
        val assertion = (factor as? PresentedFactor.Key)?.assertion
        val isKey = assertion != null &&
            isKey(store = store, step = step, attempt = attempt, account = account, assertion = assertion)
        val isCode = code != null && isCode(factors = factors, step = step, account = account, factor = code)
        return isKey || isCode
    }

    private suspend fun isKey(
        store: Passkeys,
        step: Step,
        attempt: Attempt,
        account: Uuid,
        assertion: PasskeyAssertion,
    ): Boolean {
        val stored = store.find(assertion.credential)
        val owner = ByteString(account.toByteArray())
        val isOwned = stored?.account == account && (assertion.user == null || assertion.user == owner)
        if (!isOwned) return false
        val used = passkeys.asserted(
            passkey = stored.passkey,
            assertion = assertion,
            challenge = attempt.challenge,
        )
        if (used != null) store.use(used, step.at)
        return used != null
    }

    private suspend fun isCode(factors: Factors, step: Step, account: Uuid, factor: PresentedFactor.Code): Boolean =
        when (factor.method) {
            Method.Totp -> isTotp(factors = factors, step = step, account = account, code = factor.code)
            Method.Recovery -> isRecovery(factors = factors, account = account, code = factor.code, at = step.at)
            Method.Password, Method.Passkey -> false
        }

    private suspend fun isTotp(factors: Factors, step: Step, account: Uuid, code: String): Boolean {
        val used = factors.authenticators(isConfirmed = true).firstNotNullOfOrNull { authenticator ->
            val matching = matching(step = step, account = account, authenticator = authenticator, code = code)
            matching?.let { found -> authenticator.id to found }
        }
        return used?.let { (id, found) -> factors.use(authenticator = id, step = found, at = step.at) } ?: false
    }

    suspend fun matching(step: Step, account: Uuid, authenticator: Authenticator, code: String): Long? {
        val purpose = Authenticator.purpose(tenant = step.tenant, account = account, id = authenticator.id)
        val opened = tools.sealing.open(authenticator.sealed, purpose).getOrNull() ?: return null
        val totp = Totp(tools.crypto, authenticator.digest)
        return SecretBytes.copyOf(opened).use { secret ->
            totp.matchingStep(key = secret, code = code, now = step.at, lastStep = authenticator.lastStep)
        }
    }

    private suspend fun isRecovery(factors: Factors, account: Uuid, code: String, at: Instant): Boolean {
        val ring = tools.peppers()
        val keys = ring.ids.mapNotNull(ring::get)
        val digests = keys.mapNotNull { key ->
            tools.recovery.digestOrNull(code = code, account = "$account", pepper = key)
        }
        return factors.useRecovery(digests, at)
    }
}
