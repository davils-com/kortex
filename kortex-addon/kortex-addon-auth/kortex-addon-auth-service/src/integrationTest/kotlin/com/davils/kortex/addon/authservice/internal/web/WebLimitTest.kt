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

import com.davils.kortex.addon.authguard.Assurance
import com.davils.kortex.addon.authservice.fixture.ADDRESS
import com.davils.kortex.addon.authservice.fixture.ATTEMPT
import com.davils.kortex.addon.authservice.fixture.Answer
import com.davils.kortex.addon.authservice.fixture.Browser
import com.davils.kortex.addon.authservice.fixture.CODE
import com.davils.kortex.addon.authservice.fixture.CONFLICT
import com.davils.kortex.addon.authservice.fixture.EMAIL
import com.davils.kortex.addon.authservice.fixture.FACTOR
import com.davils.kortex.addon.authservice.fixture.LABEL
import com.davils.kortex.addon.authservice.fixture.NEW_ADDRESS
import com.davils.kortex.addon.authservice.fixture.NEXT
import com.davils.kortex.addon.authservice.fixture.PASSWORD
import com.davils.kortex.addon.authservice.fixture.PHONE
import com.davils.kortex.addon.authservice.fixture.PHRASE_FIELD
import com.davils.kortex.addon.authservice.fixture.PROOF
import com.davils.kortex.addon.authservice.fixture.PROOFS
import com.davils.kortex.addon.authservice.fixture.PROVING
import com.davils.kortex.addon.authservice.fixture.REFUSED
import com.davils.kortex.addon.authservice.fixture.REGISTRATIONS
import com.davils.kortex.addon.authservice.fixture.RESETS
import com.davils.kortex.addon.authservice.fixture.THROTTLED
import com.davils.kortex.addon.authservice.fixture.TOKEN
import com.davils.kortex.addon.authservice.fixture.TOTP
import com.davils.kortex.addon.authservice.fixture.UNKNOWN_TICKET
import com.davils.kortex.addon.authservice.fixture.WebBench
import com.davils.kortex.addon.authservice.fixture.sent
import com.davils.kortex.addon.authservice.fixture.signIn
import com.davils.kortex.addon.authservice.fixture.signedIn
import com.davils.kortex.addon.authservice.fixture.throttleOf
import com.davils.kostgres.core.statement.statement
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.JsonObject
import kotlin.time.Duration.Companion.minutes

private const val UNAVAILABLE: Int = 503
private const val GUESSES: Int = 7
private const val MOST_APPS: Int = 5
private const val METHOD: String = "method"
private const val CODE_TEXT: String = "123456"
private val Answer.pause: Int
    get() {
        val told = headers["Retry-After"].orEmpty()
        return told.toInt()
    }

private suspend fun WebBench.tokens(): Set<String> =
    accounts.mailed().mapNotNullTo(mutableSetOf()) { (_, token) -> token?.let(Wire::shown) }

private suspend fun WebBench.token(path: String, body: JsonObject): String {
    val before = tokens()
    val visitor = browser()
    visitor.post(path, body)
    val added = tokens() - before
    return added.single()
}

private suspend fun answersOf(user: Browser, calls: Map<String, suspend (Browser) -> Answer>): Map<String, Answer> =
    calls.mapValues { (_, call) -> call(user) }

class WebLimitTest : FunSpec({
    context("a service with too many passwords to check") {
        test("says at every way in that it is busy, and loses no link of a mail") {
            WebBench.serve { bench ->
                bench.accounts.account(email = ADDRESS)
                val user = bench.signedIn()
                val registration = sent(EMAIL to NEW_ADDRESS, PHRASE_FIELD to PASSWORD)
                val verifying = bench.token(REGISTRATIONS, registration)
                val resetting = bench.token(RESETS, sent(EMAIL to ADDRESS))
                bench.overload()
                val answers = answersOf(
                    user,
                    mapOf(
                        "login" to { browser -> browser.signIn() },
                        "registration" to { browser -> browser.post(REGISTRATIONS, registration) },
                        "verification" to { browser ->
                            val form = sent(TOKEN to verifying, PHRASE_FIELD to PASSWORD)
                            browser.post("$REGISTRATIONS/verification", form)
                        },
                        "reset" to { browser ->
                            browser.post("$RESETS/confirmation", sent(TOKEN to resetting, PHRASE_FIELD to NEXT))
                        },
                        "change" to { browser ->
                            browser.put("me/password", sent("current" to PASSWORD, "next" to NEXT))
                        },
                        "proof" to { browser -> browser.post(PROOF, sent(PHRASE_FIELD to PASSWORD)) },
                    ),
                )
                answers.forEach { (name, answer) -> withClue(name) { answer.status shouldBe UNAVAILABLE } }
            }
        }
    }

    context("a network with too many attempts") {
        test("is told the pause at every way in") {
            WebBench.serve { bench ->
                val account = bench.accounts.account(email = ADDRESS)
                val user = bench.signedIn()
                bench.accounts.authenticator(account)
                val next = bench.browser()
                val attempt = next.signIn().text(ATTEMPT)
                val proving = user.post(PROOFS).text(ATTEMPT)
                bench.throttle(throttleOf(attempts = 0, recoveryTime = 1.minutes))
                val factor = sent(ATTEMPT to attempt, METHOD to "totp", CODE to CODE_TEXT)
                val proof = sent(ATTEMPT to proving, METHOD to "totp", CODE to CODE_TEXT)
                bench.browser().signIn(NEXT)
                val answers = answersOf(
                    user,
                    mapOf(
                        "login" to { browser -> browser.signIn() },
                        "factor" to { browser -> browser.post(FACTOR, factor) },
                        "registration" to { browser ->
                            browser.post(REGISTRATIONS, sent(EMAIL to NEW_ADDRESS, PHRASE_FIELD to PASSWORD))
                        },
                        "verification" to { browser ->
                            val form = sent(TOKEN to UNKNOWN_TICKET, PHRASE_FIELD to PASSWORD)
                            browser.post("$REGISTRATIONS/verification", form)
                        },
                        "reset" to { browser -> browser.post(RESETS, sent(EMAIL to ADDRESS)) },
                        "proof" to { browser -> browser.post(PROVING, proof) },
                    ),
                )
                answers.forEach { (name, answer) ->
                    withClue("$name $answer") {
                        answer.status shouldBe THROTTLED
                        answer.pause shouldBeGreaterThan 0
                    }
                }
            }
        }
    }

    context("the code of a new app") {
        test("cannot be guessed, and a full list takes no further app") {
            WebBench.serve { bench ->
                val account = bench.accounts.account()
                val user = bench.signedIn()
                user.post(TOTP, sent(LABEL to PHONE))
                val answers = List(GUESSES) { user.post("$TOTP/confirmation", sent(CODE to CODE_TEXT)) }
                answers.first().status shouldBe REFUSED
                answers.last().status shouldBe THROTTLED
                user.post(TOTP, sent(LABEL to " ")).status shouldBe REFUSED
                repeat(MOST_APPS) { bench.accounts.authenticator(account) }
                val proving = statement("update kortex_auth.sessions set assurance = '${Assurance.Multiple.reference}'")
                bench.accounts.within { execute(proving).bind() }
                user.post(TOTP, sent(LABEL to PHONE)).status shouldBe CONFLICT
            }
        }
    }

    context("a database that refuses") {
        test("is a service that is unavailable, never a user who is unknown") {
            WebBench.serve { bench ->
                bench.accounts.account()
                val user = bench.signedIn()
                bench.revoke("identifiers")
                user.get("me").status shouldBe UNAVAILABLE
                bench.browser().signIn().status shouldBe UNAVAILABLE
                bench.revoke("tenants")
                bench.accounts.clock.advance(1.minutes)
                bench.browser().signIn().status shouldBe UNAVAILABLE
            }
        }
    }
})
