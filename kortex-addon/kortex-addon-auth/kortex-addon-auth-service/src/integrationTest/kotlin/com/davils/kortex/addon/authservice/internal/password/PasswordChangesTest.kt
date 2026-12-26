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

package com.davils.kortex.addon.authservice.internal.password

import com.davils.kortex.addon.authservice.PasswordProblem
import com.davils.kortex.addon.authservice.PasswordRules
import com.davils.kortex.addon.authservice.fixture.AuthDatabase
import com.davils.kortex.addon.authservice.fixture.LoginBench
import com.davils.kortex.addon.authservice.fixture.Servers
import com.davils.kortex.addon.authservice.fixture.orThrow
import com.davils.kortex.addon.authservice.fixture.rulesOf
import com.davils.kortex.addon.authservice.fixture.throttleOf
import com.davils.kortex.addon.authservice.internal.account.Accounts
import com.davils.kortex.addon.authservice.internal.factor.Method
import com.davils.kortex.addon.authservice.internal.login.Guard
import com.davils.kortex.addon.authservice.internal.login.LoginResult
import com.davils.kortex.addon.authservice.internal.login.LoginRules
import com.davils.kortex.addon.authservice.internal.session.Session
import com.davils.krypt.core.SecretText
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.uuid.Uuid

private const val MAIL: String = "miriam@example.org"
private const val OTHER: String = "other@example.org"
private const val PHRASE: String = LoginBench.PHRASE
private const val NEXT: String = "another phrase for the tests"
private const val FASTER: String = "the phrase of somebody faster"
private const val SHORT: String = "short"
private const val WRONG: String = "a wrong phrase for the tests"
private const val FREE: Int = 5
private const val MAILS: Int = 3
private const val RIVALS: Int = 6

private suspend fun bench(block: suspend (LoginBench) -> Unit) {
    AuthDatabase(Servers.shared()).migrated { database -> block(LoginBench.of(database)) }
}

private fun LoginBench.changes(): PasswordChanges =
    PasswordChanges(database = tenants, tools = tools, guard = guard, inspection = inspection)

private fun LoginBench.overtaken(rival: suspend () -> Unit): PasswordChanges {
    val watched = PasswordInspection(PasswordRules()) {
        rival()
        false
    }
    return PasswordChanges(database = tenants, tools = tools, guard = guard, inspection = watched)
}

private suspend fun LoginBench.request(mail: String = MAIL): PasswordResult {
    val outcome = changes().request(tenant = tenantId, email = mail, origin = origin)
    return outcome.orThrow()
}

private suspend fun LoginBench.requested(): SecretText {
    request() shouldBe PasswordResult.MessageSent
    val (_, token) = mailed().last { (kind, _) -> kind == "reset-password" }
    return token.shouldNotBeNull()
}

private suspend fun LoginBench.reset(token: SecretText, password: String = NEXT): PasswordResult {
    val next = SecretText.of(password)
    val outcome = changes().reset(tenant = tenantId, token = token, password = next, origin = origin)
    return outcome.orThrow()
}

private suspend fun LoginBench.change(session: Session, current: String, next: String = NEXT): PasswordResult {
    val change = PasswordChange(current = SecretText.of(current), next = SecretText.of(next))
    val outcome = changes().change(tenant = tenantId, session = session, request = change, origin = origin)
    return outcome.orThrow()
}

private suspend fun LoginBench.signedIn(password: String = PHRASE, device: SecretText? = null): LoginResult.SignedIn =
    login(password = password, device = device).shouldBeInstanceOf<LoginResult.SignedIn>()

class PasswordChangesTest : FunSpec({
    context("a forgotten password") {
        test("is replaced once through a mail, which ends every session") {
            bench { bench ->
                bench.account(email = MAIL)
                val before = bench.signedIn()
                val token = bench.requested()
                bench.reset(token).shouldBeInstanceOf<PasswordResult.Changed>()
                bench.resume(before.token) shouldBe null
                bench.login(PHRASE) shouldBe LoginResult.Refused
                bench.signedIn(NEXT)
                bench.reset(token) shouldBe PasswordResult.Refused
                bench.mailed().count { (kind, _) -> kind == "password-changed" } shouldBe 1
            }
        }

        test("answers an unknown address like a known one, and refuses what is no address") {
            bench { bench ->
                bench.request() shouldBe PasswordResult.MessageSent
                bench.mailed().shouldBeEmpty()
                bench.request("nobody") shouldBe PasswordResult.Refused
                bench.request(OTHER)
                bench.request(OTHER)
                bench.request(OTHER) shouldBe PasswordResult.MessageSent
                bench.request(OTHER).shouldBeInstanceOf<PasswordResult.Throttled>()
            }
        }

        test("can always be replaced, although others ask for mails all the time") {
            bench { bench ->
                bench.account(email = MAIL)
                repeat(MAILS) { bench.request() }
                bench.request().shouldBeInstanceOf<PasswordResult.Throttled>()
                repeat(FREE) { bench.login(WRONG) }
                bench.clock.advance(31.minutes)
                val sent = bench.mailed()
                val valid = sent.first().second.shouldNotBeNull()
                bench.reset(valid, SHORT) shouldBeInvalid PasswordProblem.TooShort
                bench.reset(valid, LoginBench.KNOWN) shouldBeInvalid PasswordProblem.Known
                bench.reset(valid).shouldBeInstanceOf<PasswordResult.Changed>()
                bench.signedIn(NEXT)
                val others = bench.mailed().mapNotNull { (_, token) -> token }
                others.forEach { token -> bench.reset(token) shouldBe PasswordResult.Refused }
            }
        }

        test("is slowed down for a network that tries many links") {
            bench { bench ->
                bench.account(email = MAIL)
                val token = bench.requested()
                val throttle = throttleOf(attempts = 1, recoveryTime = 1.hours)
                val rules = LoginRules(party = rulesOf().party, network = throttle)
                val changes = PasswordChanges(
                    database = bench.tenants,
                    tools = bench.tools,
                    guard = Guard(bench.tools, rules),
                    inspection = bench.inspection,
                )
                val results = List(RIVALS) {
                    val next = SecretText.of(SHORT)
                    changes.reset(tenant = bench.tenantId, token = token, password = next, origin = bench.origin)
                }
                val last = results.last().orThrow()
                last.shouldBeInstanceOf<PasswordResult.Throttled>()
            }
        }

        test("ends with the mail after an hour") {
            bench { bench ->
                bench.account(email = MAIL)
                val token = bench.requested()
                bench.clock.advance(60.minutes)
                bench.reset(token) shouldBe PasswordResult.Refused
                bench.reset(SecretText.of("x")) shouldBe PasswordResult.Refused
            }
        }

        test("leaves no way in for a login that began with the old one") {
            bench { bench ->
                val account = bench.account(email = MAIL)
                bench.authenticator(account)
                val begun = bench.login(PHRASE).shouldBeInstanceOf<LoginResult.FactorNeeded>()
                bench.reset(bench.requested()).shouldBeInstanceOf<PasswordResult.Changed>()
                bench.confirm(begun.token, Method.Totp, bench.code()) shouldBe LoginResult.Refused
                bench.login(NEXT).shouldBeInstanceOf<LoginResult.FactorNeeded>()
            }
        }

        test("leaves no session of the old one, however the logins and the change overlap") {
            bench { bench ->
                bench.account(email = MAIL)
                val token = bench.requested()
                val (reset, logins) = coroutineScope {
                    val rivals = List(RIVALS) { async { bench.login(PHRASE) } }
                    val changed = bench.reset(token).shouldBeInstanceOf<PasswordResult.Changed>()
                    changed to rivals.awaitAll()
                }
                val opened = logins.filterIsInstance<LoginResult.SignedIn>()
                opened.forEach { signed -> bench.resume(signed.token) shouldBe null }
                bench.signedIn(password = NEXT, device = reset.device)
            }
        }
    }

    context("a new password of a user who is signed in") {
        test("needs the current one, keeps this session and ends the others") {
            bench { bench ->
                bench.account(email = MAIL)
                val other = bench.signedIn()
                val here = bench.signedIn()
                bench.change(here.session, WRONG) shouldBe PasswordResult.Refused
                val short = bench.change(session = here.session, current = PHRASE, next = SHORT)
                short shouldBeInvalid PasswordProblem.TooShort
                bench.change(here.session, PHRASE).shouldBeInstanceOf<PasswordResult.Changed>()
                bench.resume(here.token) shouldNotBe null
                bench.resume(other.token) shouldBe null
                bench.signedIn(NEXT)
            }
        }

        test("loses to one that was faster, wherever it came from") {
            bench { bench ->
                val account = bench.account(email = MAIL)
                val session = bench.signedIn().session
                val change = PasswordChange(current = SecretText.of(PHRASE), next = SecretText.of(NEXT))
                val changing = bench.overtaken {
                    val hashed = bench.tools.passwords.hash(SecretText.of(FASTER))
                    val stored = hashed.shouldNotBeNull()
                    bench.within { Accounts(this, bench.tenantId).changePassword(account, stored, bench.clock.now()) }
                }
                val changed =
                    changing.change(tenant = bench.tenantId, session = session, request = change, origin = bench.origin)
                changed.orThrow() shouldBe PasswordResult.Refused
                bench.signedIn(FASTER)
                val token = bench.requested()
                val resetting = bench.overtaken { bench.reset(token).shouldBeInstanceOf<PasswordResult.Changed>() }
                val reset = resetting.reset(
                    tenant = bench.tenantId,
                    token = token,
                    password = SecretText.of(FASTER),
                    origin = bench.origin,
                )
                reset.orThrow() shouldBe PasswordResult.Refused
                bench.signedIn(NEXT)
            }
        }

        test("is refused for an account that is gone") {
            bench { bench ->
                bench.account()
                val session = bench.signedIn().session
                val gone = Session(
                    id = session.id,
                    account = Uuid.random(),
                    assurance = session.assurance,
                    methods = session.methods,
                    authenticatedAt = session.authenticatedAt,
                    expiresAt = session.expiresAt,
                )
                bench.change(gone, PHRASE) shouldBe PasswordResult.Refused
            }
        }

        test("cannot be guessed through a stolen session") {
            bench { bench ->
                bench.account()
                val session = bench.signedIn().session
                repeat(FREE) { bench.change(session, WRONG) shouldBe PasswordResult.Refused }
                bench.change(session, PHRASE).shouldBeInstanceOf<PasswordResult.Throttled>()
            }
        }
    }

    context("a device the user signed in on before") {
        test("stays usable while somebody guesses the password elsewhere") {
            bench { bench ->
                bench.account(email = MAIL)
                val device = bench.signedIn().device.shouldNotBeNull()
                repeat(FREE) { bench.login(WRONG) }
                bench.login(PHRASE).shouldBeInstanceOf<LoginResult.Throttled>()
                bench.signedIn(device = device).device shouldBe null
                val invented = bench.tools.tokens.next()
                bench.login(password = PHRASE, device = invented).shouldBeInstanceOf<LoginResult.Throttled>()
                repeat(FREE) { bench.login(password = WRONG, device = device) shouldBe LoginResult.Refused }
                bench.login(password = PHRASE, device = device).shouldBeInstanceOf<LoginResult.Throttled>()
            }
        }

        test("is told by mail when it is not the first one, and forgotten with the password") {
            bench { bench ->
                bench.account(email = MAIL)
                val first = bench.signedIn().device.shouldNotBeNull()
                bench.mailed().shouldBeEmpty()
                bench.signedIn()
                bench.mailed().map { (kind, _) -> kind } shouldBe listOf("new-device")
                val reset = bench.reset(bench.requested()).shouldBeInstanceOf<PasswordResult.Changed>()
                bench.signedIn(password = NEXT, device = first).device shouldNotBe null
                bench.signedIn(password = NEXT, device = reset.device).device shouldBe null
            }
        }
    }
})

private infix fun PasswordResult.shouldBeInvalid(problem: PasswordProblem) {
    shouldBeInstanceOf<PasswordResult.Invalid>().problems shouldBe setOf(problem)
}
