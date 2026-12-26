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

package com.davils.kortex.addon.authservice.internal

import com.davils.kortex.addon.authservice.FieldProblem
import com.davils.kortex.addon.authservice.PasswordProblem
import com.davils.kortex.addon.authservice.TotpDigest
import com.davils.kortex.addon.authservice.internal.account.AccountState
import com.davils.kortex.addon.authservice.internal.enrollment.EnrollmentResult
import com.davils.kortex.addon.authservice.internal.factor.Method
import com.davils.kortex.addon.authservice.internal.login.LoginResult
import com.davils.kortex.addon.authservice.internal.login.Origin
import com.davils.kortex.addon.authservice.internal.login.PresentedFactor
import com.davils.kortex.addon.authservice.internal.login.StepUpResult
import com.davils.kortex.addon.authservice.internal.password.PasswordChange
import com.davils.kortex.addon.authservice.internal.password.PasswordResult
import com.davils.kortex.addon.authservice.internal.registration.RegistrationResult
import com.davils.kortex.addon.authservice.internal.registration.VerificationResult
import com.davils.krypt.core.SecretText
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import kotlin.time.Instant
import kotlin.uuid.Uuid

private const val HIDDEN: String = "hidden-value"
private val hidden: SecretText = SecretText.of(HIDDEN)
private val until: Instant = Instant.fromEpochSeconds(0)

private val paused: String = "Throttled(until=$until)"

class ResultTextsTest : FunSpec({
    context("the results of the ways in") {
        test("show themselves without what they carry") {
            listOf(
                EnrollmentResult.TotpOffered(
                    id = Uuid.NIL,
                    name = HIDDEN,
                    secret = hidden,
                    digest = TotpDigest.Sha1,
                ),
                EnrollmentResult.Enrolled(recoveryCodes = listOf(HIDDEN), signedIn = null),
                PasswordResult.Changed(device = hidden),
                PasswordChange(current = hidden, next = hidden),
                PresentedFactor.Code(Method.Totp, HIDDEN),
                Origin(network = HIDDEN, device = HIDDEN, token = hidden),
            ).forEach { result -> "$result" shouldNotContain HIDDEN }
        }

        test("say why and until when") {
            val texts = mapOf(
                LoginResult.NotActive(AccountState.Disabled) to "NotActive(Disabled)",
                LoginResult.Throttled(until) to paused,
                StepUpResult.Throttled(until) to paused,
                EnrollmentResult.Throttled(until) to paused,
                PasswordResult.Throttled(until) to paused,
                RegistrationResult.Throttled(until) to paused,
                VerificationResult.Throttled(until) to paused,
                VerificationResult.Verified(AccountState.Active) to "Verified(Active)",
                RegistrationResult.Created(AccountState.Waiting) to "Created(Waiting)",
                PasswordResult.Invalid(setOf(PasswordProblem.Known)) to "Invalid([Known])",
                RegistrationResult.Invalid(
                    password = emptySet(),
                    fields = mapOf("company" to FieldProblem.Missing),
                ) to "Invalid({company=Missing}, [])",
            )
            texts.forEach { (result, text) -> "$result" shouldBe text }
        }
    }
})
