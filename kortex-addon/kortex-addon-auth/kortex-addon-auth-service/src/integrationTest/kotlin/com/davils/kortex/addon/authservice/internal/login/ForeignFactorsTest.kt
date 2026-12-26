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

import com.davils.kortex.addon.authservice.fixture.AuthDatabase
import com.davils.kortex.addon.authservice.fixture.LoginBench
import com.davils.kortex.addon.authservice.fixture.Servers
import com.davils.kortex.addon.authservice.fixture.SoftKey
import com.davils.kortex.addon.authservice.fixture.orThrow
import com.davils.kortex.addon.authservice.fixture.rulesOf
import com.davils.kortex.addon.authservice.fixture.throttleOf
import com.davils.kortex.addon.authservice.internal.account.AccountState
import com.davils.kortex.addon.authservice.internal.account.Accounts
import com.davils.kortex.addon.authservice.internal.enrollment.CreatedPasskey
import com.davils.kortex.addon.authservice.internal.enrollment.EnrollmentResult
import com.davils.kortex.addon.authservice.internal.enrollment.Enrollments
import com.davils.kortex.addon.authservice.internal.enrollment.Holder
import com.davils.kortex.addon.authservice.internal.factor.Method
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlin.time.Duration.Companion.minutes
import kotlin.uuid.Uuid

private const val PHRASE: String = LoginBench.PHRASE
private const val GUESSES: Int = 4

private suspend fun bench(block: suspend (LoginBench) -> Unit) {
    AuthDatabase(Servers.shared()).migrated { database -> block(LoginBench.of(database)) }
}

private suspend fun LoginBench.started(): LoginResult.FactorNeeded {
    val started = logins().startWithPasskey(tenantId, origin)
    return started.orThrow().shouldBeInstanceOf<LoginResult.FactorNeeded>()
}

private suspend fun LoginBench.factorNeeded(): LoginResult.FactorNeeded =
    login(PHRASE).shouldBeInstanceOf<LoginResult.FactorNeeded>()

private suspend fun LoginBench.passkey(account: Uuid): SoftKey {
    val key = SoftKey.generate(tools.crypto)
    val signed = login(PHRASE).shouldBeInstanceOf<LoginResult.SignedIn>()
    val holder = Holder.Signed(signed.session)
    val enrollments = Enrollments(database = tenants, tools = tools, rules = rulesOf())
    val offered = enrollments.beginPasskey(tenant = tenantId, holder = holder, origin = origin).orThrow()
    val offer = offered.shouldBeInstanceOf<EnrollmentResult.PasskeyOffered>()
    signed.session.account shouldBe account
    val created = CreatedPasskey(offer.token, key.create(offer.request.challenge), "Key")
    val confirmed = enrollments.confirmPasskey(tenant = tenantId, holder = holder, created = created, origin = origin)
    confirmed.orThrow().shouldBeInstanceOf<EnrollmentResult.Enrolled>()
    return key
}

class ForeignFactorsTest : FunSpec({
    context("a login without a name") {
        test("takes only a passkey of this service whose user may sign in") {
            bench { bench ->
                val account = bench.account()
                val key = bench.passkey(account)
                val stranger = SoftKey.generate(bench.tools.crypto)
                val unknown = bench.started()
                val challenge = unknown.passkey.shouldNotBeNull().challenge
                bench.confirm(unknown.token, stranger.sign(challenge, account)) shouldBe LoginResult.Refused
                bench.confirm(bench.started().token, Method.Totp, "000000") shouldBe LoginResult.Refused
                bench.within {
                    Accounts(this, bench.tenantId).changeState(
                        account = account,
                        from = setOf(AccountState.Active),
                        to = AccountState.Disabled,
                        at = bench.clock.now(),
                    )
                }
                val closed = bench.started()
                val signed = key.sign(closed.passkey.shouldNotBeNull().challenge, account)
                bench.confirm(closed.token, signed) shouldBe LoginResult.Refused
            }
        }

        test("is slowed down by network") {
            bench { bench ->
                val throttle = throttleOf(attempts = 0, recoveryTime = 1.minutes)
                val rules = LoginRules(party = rulesOf().party, network = throttle)
                val results = List(GUESSES) {
                    val started = bench.logins(rules).startWithPasskey(bench.tenantId, bench.origin)
                    started.orThrow()
                }
                results.last().shouldBeInstanceOf<LoginResult.Throttled>()
            }
        }
    }

    context("a second factor") {
        test("is a passkey of the user who began, never a code in place of one") {
            bench { bench ->
                val account = bench.account()
                val key = bench.passkey(account)
                val needed = bench.factorNeeded()
                val challenge = needed.passkey.shouldNotBeNull().challenge
                bench.confirm(needed.token, key.sign(challenge, Uuid.random())) shouldBe LoginResult.Refused
                bench.confirm(needed.token, Method.Passkey, "000000") shouldBe LoginResult.Refused
                val signed = bench.confirm(needed.token, key.sign(challenge, account))
                signed.shouldBeInstanceOf<LoginResult.SignedIn>()
            }
        }

        test("is not the passkey of somebody else, and needs not name its user") {
            bench { bench ->
                val key = bench.passkey(bench.account())
                val needed = bench.factorNeeded()
                val challenge = needed.passkey.shouldNotBeNull().challenge
                val stranger = SoftKey.generate(bench.tools.crypto)
                bench.confirm(needed.token, stranger.sign(challenge)) shouldBe LoginResult.Refused
                val signed = bench.confirm(needed.token, key.sign(challenge))
                signed.shouldBeInstanceOf<LoginResult.SignedIn>()
            }
        }

        test("is worth nothing once its secret cannot be read") {
            bench { bench ->
                bench.authenticator(bench.account())
                bench.execute("update kortex_auth.authenticators set sealed = decode('00', 'hex')")
                bench.confirm(bench.factorNeeded().token, Method.Totp, bench.code()) shouldBe LoginResult.Refused
            }
        }
    }
})
