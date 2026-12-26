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

import com.davils.kortex.addon.authguard.Assurance
import com.davils.kortex.addon.authservice.fixture.AuthDatabase
import com.davils.kortex.addon.authservice.fixture.LoginBench
import com.davils.kortex.addon.authservice.fixture.Servers
import com.davils.kortex.addon.authservice.fixture.ringOf
import com.davils.kortex.addon.authservice.fixture.rulesOf
import com.davils.kortex.addon.authservice.internal.account.AccountState
import com.davils.kortex.addon.authservice.internal.account.Accounts
import com.davils.kortex.addon.authservice.internal.account.Identifier
import com.davils.kortex.addon.authservice.internal.account.IdentifierKind
import com.davils.kortex.addon.authservice.internal.factor.Method
import com.davils.kortex.addon.authservice.internal.session.SessionRules
import com.davils.kortex.addon.authservice.internal.session.Sessions
import com.davils.kortex.addon.authservice.internal.throttle.ThrottleRule
import com.davils.kortex.addon.authservice.internal.throttle.ThrottleScope
import com.davils.kortex.addon.authservice.internal.throttle.Throttles
import com.davils.krypt.core.SecretText
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.ints.shouldBeLessThanOrEqual
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.io.bytestring.encodeToByteString
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val NAME: String = LoginBench.NAME
private const val PHRASE: String = LoginBench.PHRASE
private const val WRONG: String = "another phrase"
private const val GUESSES: Int = 20
private const val OFFICE: Int = 300
private const val FREE: Int = 5

private suspend fun bench(block: suspend (LoginBench) -> Unit) {
    AuthDatabase(Servers.shared()).migrated { database -> block(LoginBench.of(database)) }
}

private suspend fun LoginBench.factorNeeded(): LoginResult.FactorNeeded =
    login(PHRASE).shouldBeInstanceOf<LoginResult.FactorNeeded>()

class LoginsTest : FunSpec({
    context("a login with a password") {
        test("opens a session that lasts while it is used and ends for good") {
            bench { bench ->
                val account = bench.account()
                val signed = bench.login(password = PHRASE, name = " Miriam").shouldBeInstanceOf<LoginResult.SignedIn>()
                signed.session.assurance shouldBe Assurance.Single
                bench.clock.advance(11.hours)
                bench.resume(signed.token).shouldNotBeNull().account shouldBe account
                bench.clock.advance(11.hours)
                bench.resume(signed.token) shouldNotBe null
                bench.clock.advance(12.hours)
                bench.resume(signed.token) shouldBe null
                val rules = rulesOf(session = SessionRules(idle = 2.hours, longest = 3.hours))
                val short = bench.login(PHRASE, rules).shouldBeInstanceOf<LoginResult.SignedIn>()
                bench.clock.advance(1.hours + 59.minutes)
                bench.resume(short.token, rules) shouldNotBe null
                bench.clock.advance(1.hours + 1.minutes)
                bench.resume(short.token, rules) shouldBe null
                val last = bench.login(PHRASE).shouldBeInstanceOf<LoginResult.SignedIn>()
                val ended = List(2) {
                    bench.within {
                        val sessions = Sessions(transaction = this, tenant = bench.tenantId, rules = SessionRules())
                        sessions.end(id = last.session.id, account = account, at = bench.clock.now())
                    }
                }
                ended shouldBe listOf(true, false)
                bench.resume(last.token) shouldBe null
            }
        }

        test("gives the same answer for a wrong password, an unknown name and no name at all") {
            bench { bench ->
                bench.account()
                listOf(NAME to WRONG, "nobody" to PHRASE, "no name" to PHRASE).forEach { (name, password) ->
                    bench.login(password = password, name = name) shouldBe LoginResult.Refused
                }
            }
        }

        test("ends every session once the account is disabled and tells the state only to its owner") {
            bench { bench ->
                val account = bench.account()
                val signed = bench.login(PHRASE).shouldBeInstanceOf<LoginResult.SignedIn>()
                bench.within {
                    Accounts(this, bench.tenantId).changeState(
                        account = account,
                        from = setOf(AccountState.Active),
                        to = AccountState.Disabled,
                        at = bench.clock.now(),
                    )
                }
                bench.resume(signed.token) shouldBe null
                bench.login(WRONG) shouldBe LoginResult.Refused
                val refused = bench.login(PHRASE).shouldBeInstanceOf<LoginResult.NotActive>()
                refused.state shouldBe AccountState.Disabled
            }
        }

        test("hashes the password again once the pepper was rotated") {
            AuthDatabase(Servers.shared()).migrated { database ->
                val bench = LoginBench.of(database)
                bench.account()
                val tools = LoginBench.toolsOf(ringOf("k2", "k1"), bench.clock)
                val logins = Logins(database = bench.tenants, tools = tools, rules = rulesOf())
                logins.start(
                    tenant = bench.tenantId,
                    name = NAME,
                    password = SecretText.of(PHRASE),
                    origin = bench.origin,
                )
                val identifier = Identifier.of(IdentifierKind.Username, NAME).shouldNotBeNull()
                val found = bench.within { Accounts(this, bench.tenantId).find(identifier) }
                val password = found.shouldNotBeNull().password
                password.shouldNotBeNull().pepper shouldBe "k2"
            }
        }
    }

    context("guessing a password") {
        test("is slowed down after five attempts, also for the right password, and never locks for good") {
            bench { bench ->
                bench.account()
                repeat(FREE) { bench.login(WRONG) shouldBe LoginResult.Refused }
                val blocked = bench.login(PHRASE).shouldBeInstanceOf<LoginResult.Throttled>()
                blocked.until shouldBe bench.clock.now() + 2.seconds
                bench.clock.advance(2.seconds)
                bench.login(WRONG) shouldBe LoginResult.Refused
                val longer = bench.login(PHRASE).shouldBeInstanceOf<LoginResult.Throttled>()
                (longer.until > bench.clock.now() + 3.seconds) shouldBe true
                bench.clock.advance(4.seconds)
                bench.login(PHRASE).shouldBeInstanceOf<LoginResult.SignedIn>()
                bench.login(WRONG) shouldBe LoginResult.Refused
            }
        }

        test("gains nothing from many attempts at the same time") {
            bench { bench ->
                bench.account()
                val results = coroutineScope {
                    val guesses = List(GUESSES) { async { bench.login(WRONG) } }
                    guesses.awaitAll()
                }
                results.count { result -> result == LoginResult.Refused } shouldBeLessThanOrEqual FREE
            }
        }

        test("pauses at most a quarter of an hour, and an office with many logins is never paused") {
            bench { bench ->
                val subject = "subject".encodeToByteString()
                bench.within {
                    val throttles = Throttles(this, bench.tenantId)
                    repeat(OFFICE) {
                        val until = throttles.charge(
                            scope = ThrottleScope.Network,
                            subject = subject,
                            rule = ThrottleRule.network,
                            at = bench.clock.now(),
                        )
                        until shouldBe null
                        throttles.refund(ThrottleScope.Network, subject)
                    }
                }
                val pauses = List(GUESSES * 2) {
                    bench.within {
                        val at = bench.clock.now()
                        val until = Throttles(this, bench.tenantId).charge(
                            scope = ThrottleScope.Account,
                            subject = subject,
                            rule = ThrottleRule.account,
                            at = at,
                        )
                        val pause = until?.let { blocked -> blocked - at } ?: Duration.ZERO
                        bench.clock.advance(pause)
                        pause
                    }
                }
                pauses.max() shouldBe 15.minutes
            }
        }
    }

    context("a login with a second factor") {
        test("needs a code, takes every code once and proves two factors") {
            bench { bench ->
                bench.authenticator(bench.account())
                val first = bench.factorNeeded()
                first.methods shouldBe setOf(Method.Totp)
                val code = bench.code()
                val signed = bench.confirm(first.token, Method.Totp, code)
                val session = signed.shouldBeInstanceOf<LoginResult.SignedIn>().session
                session.assurance shouldBe Assurance.Multiple
                bench.confirm(first.token, Method.Totp, code) shouldBe LoginResult.Refused
                bench.confirm(bench.factorNeeded().token, Method.Totp, code) shouldBe LoginResult.Refused
                bench.clock.advance(30.seconds)
                val next = bench.confirm(bench.factorNeeded().token, Method.Totp, bench.code())
                next.shouldBeInstanceOf<LoginResult.SignedIn>()
            }
        }

        test("lets one of two windows in that send the same code at the same time") {
            bench { bench ->
                bench.authenticator(bench.account())
                val windows = listOf(bench.factorNeeded(), bench.factorNeeded())
                val code = bench.code()
                val results = coroutineScope {
                    val sent = windows.map { window -> async { bench.confirm(window.token, Method.Totp, code) } }
                    sent.awaitAll()
                }
                results.count { result -> result is LoginResult.SignedIn } shouldBe 1
            }
        }

        test("ends after its time, and wrong codes slow the account down") {
            bench { bench ->
                bench.authenticator(bench.account())
                val late = bench.factorNeeded()
                bench.clock.advance(5.minutes)
                bench.confirm(late.token, Method.Totp, bench.code()) shouldBe LoginResult.Refused
                val guessed = bench.factorNeeded()
                val results = List(FREE + 1) { bench.confirm(guessed.token, Method.Totp, "000000") }
                results.count { result -> result == LoginResult.Refused } shouldBeLessThanOrEqual FREE
                bench.confirm(guessed.token, Method.Totp, bench.code()) shouldBe LoginResult.Refused
                bench.login(PHRASE).shouldBeInstanceOf<LoginResult.Throttled>()
            }
        }

        test("takes a recovery code once, never a password or an unknown token") {
            bench { bench ->
                val account = bench.account()
                bench.authenticator(account)
                val codes = bench.recoveryCodes(account)
                val first = bench.factorNeeded()
                first.methods shouldBe setOf(Method.Totp, Method.Recovery)
                bench.confirm(first.token, Method.Password, PHRASE) shouldBe LoginResult.Refused
                val signed = bench.confirm(first.token, Method.Recovery, codes.first().uppercase())
                signed.shouldBeInstanceOf<LoginResult.SignedIn>()
                bench.confirm(bench.factorNeeded().token, Method.Recovery, codes.first()) shouldBe LoginResult.Refused
                bench.confirm(SecretText.of("x"), Method.Recovery, codes.last()) shouldBe LoginResult.Refused
                bench.confirm(bench.tools.tokens.next(), Method.Recovery, codes.last()) shouldBe LoginResult.Refused
            }
        }

        test("asks a user without one to set it up where the tenant demands it") {
            bench { bench ->
                bench.account()
                val result = bench.login(PHRASE, rulesOf(isSecondFactorRequired = true))
                result.shouldBeInstanceOf<LoginResult.EnrollmentNeeded>()
            }
        }
    }
})
