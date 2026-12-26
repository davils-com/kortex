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

import com.davils.kortex.addon.authservice.Applicant
import com.davils.kortex.addon.authservice.FieldKind
import com.davils.kortex.addon.authservice.FieldProblem
import com.davils.kortex.addon.authservice.Presence
import com.davils.kortex.addon.authservice.RegistrationCheck
import com.davils.kortex.addon.authservice.RegistrationField
import com.davils.kortex.addon.authservice.RegistrationMode
import com.davils.kortex.addon.authservice.fixture.ACCEPTED
import com.davils.kortex.addon.authservice.fixture.ADDRESS
import com.davils.kortex.addon.authservice.fixture.COMPANY
import com.davils.kortex.addon.authservice.fixture.DONE
import com.davils.kortex.addon.authservice.fixture.EMAIL
import com.davils.kortex.addon.authservice.fixture.FIELDS
import com.davils.kortex.addon.authservice.fixture.FORBIDDEN
import com.davils.kortex.addon.authservice.fixture.IDENTIFIERS
import com.davils.kortex.addon.authservice.fixture.INVALID
import com.davils.kortex.addon.authservice.fixture.LOGINS
import com.davils.kortex.addon.authservice.fixture.LoginBench
import com.davils.kortex.addon.authservice.fixture.ME
import com.davils.kortex.addon.authservice.fixture.NEW_ADDRESS
import com.davils.kortex.addon.authservice.fixture.NEXT
import com.davils.kortex.addon.authservice.fixture.OK
import com.davils.kortex.addon.authservice.fixture.OPTIONS
import com.davils.kortex.addon.authservice.fixture.PASSWORD
import com.davils.kortex.addon.authservice.fixture.PHRASE_FIELD
import com.davils.kortex.addon.authservice.fixture.PLAN
import com.davils.kortex.addon.authservice.fixture.REFUSED
import com.davils.kortex.addon.authservice.fixture.REGISTRATIONS
import com.davils.kortex.addon.authservice.fixture.RESETS
import com.davils.kortex.addon.authservice.fixture.TOKEN
import com.davils.kortex.addon.authservice.fixture.UNKNOWN_TICKET
import com.davils.kortex.addon.authservice.fixture.WRONG
import com.davils.kortex.addon.authservice.fixture.WebBench
import com.davils.kortex.addon.authservice.fixture.credentials
import com.davils.kortex.addon.authservice.fixture.part
import com.davils.kortex.addon.authservice.fixture.sent
import com.davils.kortex.addon.authservice.fixture.shouldBeSignedIn
import com.davils.kortex.addon.authservice.fixture.signIn
import com.davils.kortex.addon.authservice.fixture.signedIn
import com.davils.kortex.addon.authservice.fixture.told
import com.davils.kortex.addon.authservice.fixture.with
import com.davils.kortex.addon.authservice.internal.account.IdentifierKind
import com.davils.kortex.addon.authservice.internal.registration.RegistrationRules
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

private const val USERNAME: String = "username"
private const val UNAVAILABLE: Int = 503
private const val ADA: String = "ada"
private const val ACTIVE: String = "active"
private const val STATE: String = "state"

class WebRegistrationTest : FunSpec({
    context("a registration") {
        test("describes its form, mails a link and opens the account") {
            WebBench.serve { bench ->
                val browser = bench.browser()
                val form = browser.get("registration")
                form.text("mode") shouldBe "open"
                form.list(IDENTIFIERS) shouldHaveSize 2
                val request = sent(EMAIL to NEW_ADDRESS, PHRASE_FIELD to PASSWORD)
                val first = browser.post(REGISTRATIONS, request)
                first.status shouldBe ACCEPTED
                val second = browser.post(REGISTRATIONS, request)
                second.status shouldBe ACCEPTED
                second.body shouldBe first.body
                val token = bench.accounts.mailed().firstNotNullOf { (_, token) -> token }
                val confirmation = sent(TOKEN to Wire.shown(token), PHRASE_FIELD to PASSWORD)
                browser.post("$REGISTRATIONS/verification", confirmation).text(STATE) shouldBe ACTIVE
                browser.post("$REGISTRATIONS/verification", confirmation).status shouldBe REFUSED
                val signedIn = browser.post(LOGINS, credentials(name = NEW_ADDRESS))
                signedIn.shouldBeSignedIn()
            }
        }

        test("asks for the fields of the tenant and waits for an administrator") {
            val fields = listOf(
                RegistrationField(name = COMPANY, isRequired = true, least = 2),
                RegistrationField(name = PLAN, kind = FieldKind.Choice, offered = listOf("free", "paid")),
            )
            val identifiers = IdentifierKind.entries.associateWith { Presence.Optional }
            val rules = RegistrationRules(RegistrationMode.Approval, identifiers = identifiers, fields = fields)
            WebBench.serve(registration = rules) { bench ->
                val browser = bench.browser()
                val form = browser.get("registration")
                form.text("mode") shouldBe "approval"
                form.list(IDENTIFIERS) shouldHaveSize IdentifierKind.entries.size
                val (company, plan) = form.list(FIELDS).map { field -> field.jsonObject }
                company.told("isRequired") shouldBe "true"
                plan.getValue(OPTIONS).jsonArray shouldHaveSize 2
                val user = sent(USERNAME to ADA, "phone" to "+49 30 1234567", PHRASE_FIELD to PASSWORD)
                val answers = sent(COMPANY to "Acme", PLAN to "paid")
                browser.post(REGISTRATIONS, user).part(FIELDS).keys shouldBe setOf(COMPANY)
                val answer = browser.post(REGISTRATIONS, with(fields = user, name = FIELDS, value = answers))
                answer.status shouldBe ACCEPTED
                answer.text(STATE) shouldBe "waiting"
                val refused = browser.post(LOGINS, credentials(name = ADA))
                refused.status shouldBe FORBIDDEN
                refused.code shouldBe "notActive"
            }
        }

        test("shows the user what it asked for, also what is stored encrypted") {
            val fields = listOf(
                RegistrationField(name = COMPANY),
                RegistrationField(name = "birthday", kind = FieldKind.Date, isSealed = true),
            )
            val rules = RegistrationRules(
                identifiers = mapOf(IdentifierKind.Username to Presence.Required),
                fields = fields,
            )
            WebBench.serve(registration = rules) { bench ->
                val browser = bench.browser()
                val answers = sent(COMPANY to "Acme", "birthday" to "1990-05-17")
                val user = sent(USERNAME to ADA, PHRASE_FIELD to PASSWORD)
                val answer = browser.post(REGISTRATIONS, with(fields = user, name = FIELDS, value = answers))
                answer.text(STATE) shouldBe ACTIVE
                browser.post(LOGINS, credentials(name = ADA)).shouldBeSignedIn()
                browser.get(ME).part(FIELDS) shouldBe answers
            }
        }

        test("asks the application, and creates nothing while that cannot answer") {
            val answers = ArrayDeque(
                listOf(
                    { mapOf(COMPANY to FieldProblem.Rejected) },
                    { error("The register does not answer") },
                    { emptyMap() },
                ),
            )
            val asked = mutableListOf<Applicant>()
            val check = object : RegistrationCheck {
                override val name: String = "companies"

                override suspend fun check(applicant: Applicant): Map<String, FieldProblem> {
                    asked += applicant
                    return answers.removeFirst().invoke()
                }
            }
            val rules = RegistrationRules(
                identifiers = mapOf(IdentifierKind.Username to Presence.Required),
                fields = listOf(RegistrationField(name = COMPANY)),
                checks = { listOf(check) },
            )
            WebBench.serve(registration = rules) { bench ->
                val browser = bench.browser()
                val user = sent(USERNAME to ADA, PHRASE_FIELD to PASSWORD)
                val body = with(fields = user, name = FIELDS, value = sent(COMPANY to "Acme"))
                val refused = browser.post(REGISTRATIONS, body)
                refused.part(FIELDS).told(COMPANY) shouldBe "rejected"
                browser.post(REGISTRATIONS, body).status shouldBe UNAVAILABLE
                browser.post(REGISTRATIONS, body).text(STATE) shouldBe ACTIVE
                val applicant = asked.first()
                applicant.username shouldBe ADA
                applicant.fields shouldBe sent(COMPANY to "Acme")
                "$applicant" shouldBe "Applicant(${applicant.tenant}, [$COMPANY])"
            }
        }

        test("needs an invitation where the tenant wants one") {
            WebBench.serve(registration = RegistrationRules(RegistrationMode.Invitation)) { bench ->
                val request = sent(EMAIL to NEW_ADDRESS, PHRASE_FIELD to PASSWORD, "invitation" to UNKNOWN_TICKET)
                val answer = bench.browser().post(REGISTRATIONS, request)
                answer.status shouldBe FORBIDDEN
                answer.code shouldBe "notAllowed"
            }
        }

        test("names what is wrong with it") {
            WebBench.serve { bench ->
                val request = sent(EMAIL to "no address", PHRASE_FIELD to LoginBench.KNOWN)
                val answer = bench.browser().post(REGISTRATIONS, request)
                answer.status shouldBe INVALID
                answer.part(FIELDS).keys shouldBe setOf(EMAIL)
                answer.list(PHRASE_FIELD) shouldBe listOf(JsonPrimitive("known"))
            }
        }
    }

    context("a password") {
        test("is changed with the old one, which ends the other sessions") {
            WebBench.serve { bench ->
                bench.accounts.account()
                val (user, other) = List(2) { bench.signedIn() }
                val wrong = sent("current" to WRONG, "next" to NEXT)
                user.put("me/password", wrong).status shouldBe REFUSED
                user.put("me/password", sent("current" to PASSWORD, "next" to NEXT)).status shouldBe DONE
                user.get(ME).status shouldBe OK
                other.get(ME).status shouldBe REFUSED
                val again = bench.browser().signIn(NEXT)
                again.shouldBeSignedIn()
            }
        }

        test("is reset by a link in a mail, and nobody learns whether the address is known") {
            WebBench.serve { bench ->
                bench.accounts.account(email = ADDRESS)
                val browser = bench.browser()
                val known = browser.post(RESETS, sent(EMAIL to ADDRESS))
                val unknown = browser.post(RESETS, sent(EMAIL to "nobody@example.org"))
                known.status shouldBe ACCEPTED
                unknown.status shouldBe known.status
                unknown.body shouldBe known.body
                val token = bench.accounts.mailed().firstNotNullOf { (_, token) -> token }
                val reset = sent(TOKEN to Wire.shown(token), PHRASE_FIELD to NEXT)
                browser.post("$RESETS/confirmation", reset).status shouldBe DONE
                browser.signIn(NEXT).shouldBeSignedIn()
            }
        }
    }
})
