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

package com.davils.kortex.addon.authservice.internal.web

import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.addon.authservice.api.model.AuthLoginAnswer
import com.davils.kortex.addon.authservice.api.model.AuthLoginStatus
import com.davils.kortex.addon.authservice.internal.login.LoginResult
import com.davils.kortex.addon.authservice.internal.login.LoginRules

internal class LoginAnswers(rules: LoginRules) {
    private val forms = PasskeyForms(rules)

    fun signedIn(result: LoginResult.SignedIn): AuthLoginAnswer =
        AuthLoginAnswer(status = AuthLoginStatus.SIGNED_IN, expiresAt = result.session.expiresAt)

    fun needed(result: LoginResult.FactorNeeded): AuthLoginAnswer = AuthLoginAnswer(
        status = AuthLoginStatus.FACTOR_NEEDED,
        attempt = Wire.shown(result.token),
        methods = result.methods.map(Wire::method),
        passkey = result.passkey?.let(forms::requested),
        expiresAt = result.expiresAt,
    )

    fun of(visit: Visit, result: LoginResult): Outcome<AuthLoginAnswer, Refusal> = when (result) {
        is LoginResult.SignedIn -> {
            visit.signedIn(result)
            Outcome.Success(signedIn(result))
        }

        is LoginResult.FactorNeeded -> {
            Outcome.Success(needed(result))
        }

        is LoginResult.EnrollmentNeeded -> {
            val answer = AuthLoginAnswer(
                status = AuthLoginStatus.ENROLLMENT_NEEDED,
                attempt = Wire.shown(result.token),
                expiresAt = result.expiresAt,
            )
            Outcome.Success(answer)
        }

        is LoginResult.NotActive -> {
            Outcome.Failure(Refusal.notActive)
        }

        is LoginResult.Throttled -> {
            Outcome.Failure(Refusal.throttled(result.until))
        }

        LoginResult.Refused -> {
            Outcome.Failure(Refusal.refused)
        }

        LoginResult.Overloaded -> {
            Outcome.Failure(Refusal.unavailable)
        }
    }
}
