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
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.addon.authservice.TotpDigest
import com.davils.kortex.addon.authservice.fixture.AuthDatabase
import com.davils.kortex.addon.authservice.fixture.FrontDesk
import com.davils.kortex.addon.authservice.fixture.LoginBench
import com.davils.kortex.addon.authservice.fixture.Servers
import com.davils.kortex.addon.authservice.fixture.credentials
import com.davils.kortex.addon.authservice.fixture.request
import com.davils.kortex.addon.authservice.fixture.rulesOf
import com.davils.kortex.addon.authservice.fixture.signedIn
import com.davils.kortex.addon.authservice.fixture.told
import com.davils.kortex.addon.authservice.internal.enrollment.EnrollmentResult
import com.davils.kortex.addon.authservice.internal.passkey.PasskeyRequest
import com.davils.kortex.addon.authservice.internal.registration.RegistrationRules
import com.davils.kortex.addon.authservice.internal.token.id
import com.davils.krypt.core.SecretText
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import kotlinx.io.bytestring.ByteString
import kotlin.uuid.Uuid

class EnrollmentAnswersTest : FunSpec({
    context("a result that does not fit the question") {
        test("is told as a fault of the service and never as a success") {
            AuthDatabase(Servers.shared()).migrated { database ->
                val bench = LoginBench.of(database)
                val front = FrontDesk(bench = bench, login = rulesOf(), registration = RegistrationRules())
                val opened = front.desks().open("t-${bench.tenantId}")
                val desk = opened.getOrNull().shouldNotBeNull()
                val at = bench.clock.now()
                val visit = Visit(desk = Outcome.Success(desk), origin = bench.origin, at = at)
                val answers = EnrollmentAnswers(visit, desk)
                val totp = EnrollmentResult.TotpOffered(
                    id = Uuid.random(),
                    name = "a",
                    secret = SecretText.of("synthetic"),
                    digest = TotpDigest.Sha1,
                )
                val passkey = EnrollmentResult.PasskeyOffered(
                    token = SecretText.of("synthetic"),
                    user = ByteString(),
                    name = "a",
                    request = PasskeyRequest(challenge = ByteString(), credentials = emptyList()),
                    expiresAt = at,
                )
                val told = listOf(
                    answers.totp(passkey),
                    answers.totp(EnrollmentResult.Removed),
                    answers.passkey(totp),
                    answers.passkey(EnrollmentResult.Enrolled(emptyList(), signedIn = null)),
                    answers.enrolled(EnrollmentResult.Removed),
                    answers.removed(totp),
                )
                told.map { answer -> answer.failureOrNull() }.toSet() shouldBe setOf(Refusal.unavailable)
                visit.cookies.size shouldBe 0
            }
        }
    }
})
