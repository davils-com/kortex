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

package com.davils.kortex.addon.authservice.internal.administration

import com.davils.kortex.addon.authservice.PasswordRules
import com.davils.kortex.addon.authservice.RegistrationMode
import com.davils.kortex.addon.authservice.internal.login.LoginRules
import com.davils.kortex.addon.authservice.internal.registration.RegistrationRules
import com.davils.kortex.addon.authservice.internal.session.SessionRules
import com.davils.kortex.addon.authservice.internal.tenant.TenantSettings
import com.davils.kortex.addon.authservice.internal.web.Rulings
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

internal class Tightening(private val rules: Rulings) {
    private val isFactorRequired: Boolean get() = rules.login.isSecondFactorRequired

    fun apply(settings: TenantSettings): Rulings = Rulings(
        login = loginOf(settings),
        registration = registrationOf(settings),
        password = passwordOf(settings),
        tokens = rules.tokens,
        isKnown = rules.isKnown,
        isLeavingAllowed = rules.isLeavingAllowed,
    )

    fun problems(settings: TenantSettings): List<String> {
        val session = rules.login.session
        val lengths = rules.password.minimumLength..rules.password.maximumLength
        val parts = mapOf(
            "registration" to (settings.registration?.let { mode -> mode >= rules.registration.mode } ?: true),
            "isSecondFactorRequired" to (settings.isSecondFactorRequired != false || !isFactorRequired),
            "minimumLength" to (settings.minimumLength?.let { length -> length in lengths } ?: true),
            "idleMinutes" to isShorter(settings.idleMinutes, session.idle),
            "longestMinutes" to isShorter(settings.longestMinutes, session.longest),
            "proofMinutes" to isShorter(settings.proofMinutes, rules.login.freshness),
        )
        return parts.filterValues { isGood -> !isGood }.keys.toList()
    }

    private fun loginOf(settings: TenantSettings): LoginRules {
        val login = rules.login
        return LoginRules(
            party = login.party,
            account = login.account,
            network = login.network,
            message = login.message,
            session = SessionRules(
                idle = shorter(login.session.idle, settings.idleMinutes),
                longest = shorter(login.session.longest, settings.longestMinutes),
            ),
            attemptLifetime = login.attemptLifetime,
            isSecondFactorRequired = login.isSecondFactorRequired || settings.isSecondFactorRequired == true,
            freshness = shorter(login.freshness, settings.proofMinutes),
            totp = login.totp,
        )
    }

    private fun registrationOf(settings: TenantSettings): RegistrationRules {
        val registration = rules.registration
        return RegistrationRules(
            mode = maxOf(a = registration.mode, b = settings.registration ?: RegistrationMode.Open),
            identifiers = registration.identifiers,
            fields = registration.fields,
            verification = registration.verification,
            messages = registration.messages,
            checks = registration.checks,
        )
    }

    private fun passwordOf(settings: TenantSettings): PasswordRules {
        val password = rules.password
        val wanted = maxOf(a = password.minimumLength, b = settings.minimumLength ?: 0)
        return PasswordRules(
            minimumLength = minOf(a = wanted, b = password.maximumLength),
            maximumLength = password.maximumLength,
            isPersonalRefused = password.isPersonalRefused,
        )
    }

    private fun isShorter(minutes: Int?, longest: Duration): Boolean =
        minutes?.let { found -> found > 0 && found.minutes <= longest } ?: true

    private fun shorter(duration: Duration, minutes: Int?): Duration =
        minutes?.let { found -> minOf(a = duration, b = found.minutes) } ?: duration
}
