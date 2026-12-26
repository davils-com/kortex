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
import com.davils.kortex.addon.authservice.api.model.AuthEnrollmentAnswer
import com.davils.kortex.addon.authservice.api.model.AuthPasskeyOffer
import com.davils.kortex.addon.authservice.api.model.AuthTotpOffer
import com.davils.kortex.addon.authservice.internal.enrollment.EnrollmentResult
import com.davils.kortex.addon.authservice.internal.login.LoginRules
import java.net.URLEncoder

internal class EnrollmentAnswers(private val visit: Visit, private val desk: Desk) {
    private val rules: LoginRules = desk.rules.login

    fun totp(result: EnrollmentResult): Outcome<AuthTotpOffer, Refusal> {
        val offered = result as? EnrollmentResult.TotpOffered
        val offer = offered?.let { found ->
            AuthTotpOffer(id = "${found.id}", secret = Wire.shown(found.secret), uri = uriOf(found))
        }
        return offer?.let { answer -> Outcome.Success(answer) } ?: refused(result)
    }

    fun passkey(result: EnrollmentResult): Outcome<AuthPasskeyOffer, Refusal> {
        val offered = result as? EnrollmentResult.PasskeyOffered
        val offer = offered?.let { found -> PasskeyForms(rules).offered(found) }
        return offer?.let { answer -> Outcome.Success(answer) } ?: refused(result)
    }

    fun enrolled(result: EnrollmentResult): Outcome<AuthEnrollmentAnswer, Refusal> {
        val enrolled = result as? EnrollmentResult.Enrolled ?: return refused(result)
        enrolled.signedIn?.let(visit::signedIn)
        val login = enrolled.signedIn?.let(LoginAnswers(rules)::signedIn)
        return Outcome.Success(AuthEnrollmentAnswer(recoveryCodes = enrolled.recoveryCodes, login = login))
    }

    fun removed(result: EnrollmentResult): Outcome<Unit, Refusal> {
        val isMissing = result == EnrollmentResult.Refused
        val refusal = Outcome.Failure(Refusal.unknown).takeIf { isMissing } ?: refused(result)
        return Outcome.Success(Unit).takeIf { result == EnrollmentResult.Removed } ?: refusal
    }

    private fun refused(result: EnrollmentResult): Outcome<Nothing, Refusal> {
        val refusal = when (result) {
            is EnrollmentResult.Throttled -> Refusal.throttled(result.until)
            EnrollmentResult.StepUpNeeded -> Refusal.proofNeeded
            EnrollmentResult.LastFactor -> Refusal.lastFactor
            EnrollmentResult.TooMany -> Refusal.tooMany
            EnrollmentResult.Refused -> Refusal.refused
            is EnrollmentResult.Enrolled -> Refusal.unavailable
            is EnrollmentResult.PasskeyOffered -> Refusal.unavailable
            is EnrollmentResult.TotpOffered -> Refusal.unavailable
            EnrollmentResult.Removed -> Refusal.unavailable
        }
        return Outcome.Failure(refusal)
    }

    private fun uriOf(offer: EnrollmentResult.TotpOffered): String {
        val issuer = encoded(desk.tenant.name)
        val label = encoded(offer.name)
        val secret = Wire.shown(offer.secret)
        val digest = offer.digest.name.uppercase()
        return "otpauth://totp/$issuer:$label?secret=$secret&issuer=$issuer&algorithm=$digest&digits=6&period=30"
    }

    private fun encoded(text: String): String {
        val form = URLEncoder.encode(text, Charsets.UTF_8)
        return form.replace(oldValue = "+", newValue = "%20")
    }
}
