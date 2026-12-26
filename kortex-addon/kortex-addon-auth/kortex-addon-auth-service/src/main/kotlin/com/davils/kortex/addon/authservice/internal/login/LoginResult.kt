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

import com.davils.kortex.addon.authservice.internal.account.AccountState
import com.davils.kortex.addon.authservice.internal.factor.Method
import com.davils.kortex.addon.authservice.internal.passkey.PasskeyRequest
import com.davils.kortex.addon.authservice.internal.session.Session
import com.davils.krypt.core.SecretText
import kotlin.time.Instant

internal sealed class LoginResult(val outcome: String) {
    class SignedIn(val session: Session, val token: SecretText, val device: SecretText?) :
        LoginResult("signed-in") {
        override fun toString(): String = "SignedIn($session)"
    }

    class FactorNeeded(
        val token: SecretText,
        val methods: Set<Method>,
        val passkey: PasskeyRequest?,
        val expiresAt: Instant,
    ) : LoginResult("factor-needed") {
        override fun toString(): String = "FactorNeeded($methods)"
    }

    class EnrollmentNeeded(val token: SecretText, val expiresAt: Instant) : LoginResult("enrollment-needed") {
        override fun toString(): String = "EnrollmentNeeded(until=$expiresAt)"
    }

    class NotActive(val state: AccountState) : LoginResult("not-active") {
        override fun toString(): String = "NotActive($state)"
    }

    class Throttled(val until: Instant) : LoginResult("throttled") {
        override fun toString(): String = "Throttled(until=$until)"
    }

    data object Refused : LoginResult("refused")

    data object Overloaded : LoginResult("overloaded")
}
