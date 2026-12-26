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

import com.davils.kortex.addon.authservice.fixture.ATTEMPT
import com.davils.kortex.addon.authservice.fixture.CODE
import com.davils.kortex.addon.authservice.fixture.CODES
import com.davils.kortex.addon.authservice.fixture.CODES_FIELD
import com.davils.kortex.addon.authservice.fixture.CONFLICT
import com.davils.kortex.addon.authservice.fixture.DONE
import com.davils.kortex.addon.authservice.fixture.FACTOR
import com.davils.kortex.addon.authservice.fixture.FACTOR_NEEDED
import com.davils.kortex.addon.authservice.fixture.FORBIDDEN
import com.davils.kortex.addon.authservice.fixture.ID
import com.davils.kortex.addon.authservice.fixture.INVALID
import com.davils.kortex.addon.authservice.fixture.KEY_LABEL
import com.davils.kortex.addon.authservice.fixture.LABEL
import com.davils.kortex.addon.authservice.fixture.LOGIN
import com.davils.kortex.addon.authservice.fixture.MANY_KEYS
import com.davils.kortex.addon.authservice.fixture.ME
import com.davils.kortex.addon.authservice.fixture.MISSING
import com.davils.kortex.addon.authservice.fixture.OFFER
import com.davils.kortex.addon.authservice.fixture.OK
import com.davils.kortex.addon.authservice.fixture.OPTIONS
import com.davils.kortex.addon.authservice.fixture.PASSKEY
import com.davils.kortex.addon.authservice.fixture.PASSKEYS
import com.davils.kortex.addon.authservice.fixture.PASSWORD
import com.davils.kortex.addon.authservice.fixture.PHONE
import com.davils.kortex.addon.authservice.fixture.PHRASE_FIELD
import com.davils.kortex.addon.authservice.fixture.PROOF
import com.davils.kortex.addon.authservice.fixture.PROOFS
import com.davils.kortex.addon.authservice.fixture.PROOF_NEEDED
import com.davils.kortex.addon.authservice.fixture.PROVING
import com.davils.kortex.addon.authservice.fixture.RECOVERY
import com.davils.kortex.addon.authservice.fixture.REFUSED
import com.davils.kortex.addon.authservice.fixture.SECRET
import com.davils.kortex.addon.authservice.fixture.SIGNED_IN
import com.davils.kortex.addon.authservice.fixture.STATUS
import com.davils.kortex.addon.authservice.fixture.SoftKey
import com.davils.kortex.addon.authservice.fixture.TOTP
import com.davils.kortex.addon.authservice.fixture.WRONG
import com.davils.kortex.addon.authservice.fixture.WebBench
import com.davils.kortex.addon.authservice.fixture.addPasskey
import com.davils.kortex.addon.authservice.fixture.assertion
import com.davils.kortex.addon.authservice.fixture.creation
import com.davils.kortex.addon.authservice.fixture.part
import com.davils.kortex.addon.authservice.fixture.rulesOf
import com.davils.kortex.addon.authservice.fixture.sent
import com.davils.kortex.addon.authservice.fixture.shouldBeSignedIn
import com.davils.kortex.addon.authservice.fixture.signIn
import com.davils.kortex.addon.authservice.fixture.signedIn
import com.davils.kortex.addon.authservice.fixture.told
import com.davils.kortex.addon.authservice.fixture.with
import com.davils.krypt.core.SecretText
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.maps.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith
import kotlinx.serialization.json.jsonObject
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds

class WebFactorTest : FunSpec({
    context("a second factor") {
        test("is set up with an app, asked for at the next login and removable after a proof") {
            WebBench.serve { bench ->
                bench.accounts.account()
                val user = bench.signedIn()
                val offer = user.post(TOTP, sent(LABEL to PHONE))
                offer.status shouldBe OK
                offer.text("uri") shouldStartWith "otpauth://totp/Acme:miriam?secret="
                val code = bench.accounts.codeOf(SecretText.of(offer.text(SECRET)))
                val enrolled = user.post("$TOTP/confirmation", sent(CODE to code))
                enrolled.list(CODES_FIELD) shouldHaveSize CODES
                bench.accounts.clock.advance(60.seconds)

                val next = bench.browser()
                val needed = next.signIn()
                needed.text(STATUS) shouldBe FACTOR_NEEDED
                next.cookies.shouldBeEmpty()
                val again = bench.accounts.codeOf(SecretText.of(offer.text(SECRET)))
                val form = sent(ATTEMPT to needed.text(ATTEMPT), "method" to "totp", CODE to again)
                next.post(FACTOR, form).shouldBeSignedIn()
                val described = next.get(ME)
                described.list("totps") shouldHaveSize 1
                described.text(CODES_FIELD) shouldBe "$CODES"
                next.delete("$TOTP/${offer.text(ID)}").status shouldBe DONE
                next.get(ME).list("totps") shouldHaveSize 0
            }
        }

        test("is a passkey that signs the user in without a password") {
            WebBench.serve { bench ->
                bench.accounts.account()
                val user = bench.signedIn()
                val key = SoftKey.generate(bench.accounts.tools.crypto)
                val offer = user.post(PASSKEYS)
                val options = offer.part(OPTIONS)
                val named = sent(OFFER to offer.text(OFFER), LABEL to KEY_LABEL)
                val confirmation = with(fields = named, name = PASSKEY, value = creation(key, options))
                user.post("$PASSKEYS/confirmation", confirmation).status shouldBe OK

                val next = bench.browser()
                val needed = next.signIn()
                val asked = needed.part(PASSKEY)
                val attempt = sent(ATTEMPT to needed.text(ATTEMPT))
                val form = with(fields = attempt, name = PASSKEY, value = assertion(key, asked))
                next.post(FACTOR, form).shouldBeSignedIn()
                next.post(FACTOR, form).status shouldBe REFUSED
                val id = Wire.text(key.credential)
                next.delete("$PASSKEYS/$id").status shouldBe DONE
                next.delete("$PASSKEYS/$id").status shouldBe MISSING
            }
        }

        test("opens the pages alone, with neither a name nor a password typed") {
            WebBench.serve { bench ->
                val account = bench.accounts.account()
                val key = SoftKey.generate(bench.accounts.tools.crypto)
                bench.signedIn().addPasskey(key).status shouldBe OK
                val browser = bench.browser()
                val needed = browser.post("logins/passkey")
                needed.text(STATUS) shouldBe FACTOR_NEEDED
                val attempt = sent(ATTEMPT to needed.text(ATTEMPT))
                val signed = assertion(key = key, options = needed.part(PASSKEY), user = account)
                browser.post(FACTOR, with(fields = attempt, name = PASSKEY, value = signed)).shouldBeSignedIn()
                val listed = browser.get(ME).list("passkeys")
                val passkey = listed.single().jsonObject
                passkey.told(ID) shouldBe Wire.text(key.credential)
                passkey.told(LABEL) shouldBe KEY_LABEL
            }
        }

        test("proves the user again, and its recovery codes can be renewed") {
            WebBench.serve { bench ->
                val account = bench.accounts.account()
                val user = bench.signedIn()
                val key = SoftKey.generate(bench.accounts.tools.crypto)
                user.addPasskey(key).status shouldBe OK
                bench.accounts.clock.advance(1.hours)
                user.post(RECOVERY).code shouldBe PROOF_NEEDED
                val needed = user.post(PROOFS)
                needed.status shouldBe OK
                val attempt = sent(ATTEMPT to needed.text(ATTEMPT))
                user.post(PROVING, attempt).status shouldBe INVALID
                val signed = assertion(key = key, options = needed.part(PASSKEY), user = account)
                val form = with(fields = attempt, name = PASSKEY, value = signed)
                user.post(PROVING, form).status shouldBe DONE
                user.post(PROVING, form).status shouldBe REFUSED
                user.post(RECOVERY).list(CODES_FIELD) shouldHaveSize CODES
            }
        }

        test("cannot be the last one to go where the tenant demands one, nor one of too many") {
            WebBench.serve(login = rulesOf(isSecondFactorRequired = true)) { bench ->
                bench.accounts.account()
                val browser = bench.browser()
                val attempt = browser.signIn().text(ATTEMPT)
                val key = SoftKey.generate(bench.accounts.tools.crypto)
                val offer = browser.post("logins/passkeys", sent(ATTEMPT to attempt))
                val named = sent(ATTEMPT to attempt, OFFER to offer.text(OFFER), LABEL to KEY_LABEL)
                val created = with(fields = named, name = PASSKEY, value = creation(key, offer.part(OPTIONS)))
                val done = browser.post("logins/passkeys/confirmation", created)
                done.part(LOGIN).told(STATUS) shouldBe SIGNED_IN
                val last = browser.delete("$PASSKEYS/${Wire.text(key.credential)}")
                last.status shouldBe CONFLICT
                last.code shouldBe "lastFactor"
                val statuses = List(MANY_KEYS) {
                    val next = SoftKey.generate(bench.accounts.tools.crypto)
                    browser.addPasskey(next).status
                }
                statuses.toSet() shouldBe setOf(OK, CONFLICT)
                statuses.last() shouldBe CONFLICT
            }
        }

        test("is unknown when no factor has the name") {
            WebBench.serve { bench ->
                bench.accounts.account()
                val user = bench.signedIn()
                listOf("$TOTP/none", "$PASSKEYS/A", "$PASSKEYS/AAAA").forEach { path ->
                    user.delete(path).status shouldBe MISSING
                }
            }
        }

        test("is set up during the login when the tenant demands one") {
            WebBench.serve(login = rulesOf(isSecondFactorRequired = true)) { bench ->
                bench.accounts.account()
                val browser = bench.browser()
                val needed = browser.signIn()
                needed.text(STATUS) shouldBe "enrollmentNeeded"
                browser.get(ME).status shouldBe REFUSED
                val attempt = needed.text(ATTEMPT)
                val offer = browser.post("logins/totp", sent(ATTEMPT to attempt, LABEL to PHONE))
                val code = bench.accounts.codeOf(SecretText.of(offer.text(SECRET)))
                val done = browser.post("logins/totp/confirmation", sent(ATTEMPT to attempt, CODE to code))
                done.part(LOGIN).told(STATUS) shouldBe SIGNED_IN
                browser.get(ME).status shouldBe OK
            }
        }

        test("asks for a fresh proof when the login is old") {
            WebBench.serve { bench ->
                bench.accounts.account()
                val user = bench.signedIn()
                bench.accounts.clock.advance(1.hours)
                val refused = user.post(TOTP, sent(LABEL to PHONE))
                refused.status shouldBe FORBIDDEN
                refused.code shouldBe PROOF_NEEDED
                user.post(PROOF, sent(PHRASE_FIELD to WRONG)).status shouldBe REFUSED
                user.post(PROOF, sent(PHRASE_FIELD to PASSWORD)).status shouldBe DONE
                user.post(TOTP, sent(LABEL to PHONE)).status shouldBe OK
            }
        }
    }
})
