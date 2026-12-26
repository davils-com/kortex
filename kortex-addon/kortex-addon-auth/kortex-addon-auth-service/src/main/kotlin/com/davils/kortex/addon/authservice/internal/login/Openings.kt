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

import com.davils.kortex.addon.authservice.internal.factor.Method
import com.davils.kortex.addon.authservice.internal.passkey.PasskeyRequest
import com.davils.kortex.addon.authservice.internal.passkey.Passkeys
import com.davils.kostgres.core.transaction.Transaction
import kotlinx.io.bytestring.ByteString
import kotlin.uuid.Uuid

private const val CHALLENGE_BYTES: Int = 32

internal class Openings(private val tools: Toolbox, private val rules: LoginRules) {
    suspend fun open(
        transaction: Transaction,
        step: Step,
        account: Uuid?,
        purpose: AttemptPurpose,
        proven: Set<Method>,
    ): Opening {
        val token = tools.tokens.next()
        val random = tools.crypto.environment.random
        val challenge = random.bytes(CHALLENGE_BYTES)
        val attempt = Attempt(
            digest = tools.tokens.digestOf(token),
            account = account,
            purpose = purpose,
            methods = proven,
            challenge = ByteString(challenge),
            expiresAt = step.at + rules.attemptLifetime,
        )
        Attempts(transaction, step.tenant).begin(attempt, step.at)
        val credentials = account?.let { owner -> Passkeys(transaction, step.tenant).credentials(owner) }.orEmpty()
        return Opening(
            token = token,
            passkey = PasskeyRequest(attempt.challenge, credentials),
            expiresAt = attempt.expiresAt,
        )
    }
}
