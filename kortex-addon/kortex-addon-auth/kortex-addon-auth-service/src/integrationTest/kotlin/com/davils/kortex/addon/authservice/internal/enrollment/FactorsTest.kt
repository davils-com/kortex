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

package com.davils.kortex.addon.authservice.internal.enrollment

import com.davils.kortex.addon.authguard.Assurance
import com.davils.kortex.addon.authservice.TotpDigest
import com.davils.kortex.addon.authservice.fixture.AuthDatabase
import com.davils.kortex.addon.authservice.fixture.LoginBench
import com.davils.kortex.addon.authservice.fixture.Servers
import com.davils.kortex.addon.authservice.fixture.SoftKey
import com.davils.kortex.addon.authservice.fixture.orThrow
import com.davils.kortex.addon.authservice.fixture.rulesOf
import com.davils.kortex.addon.authservice.internal.factor.Method
import com.davils.kortex.addon.authservice.internal.login.LoginResult
import com.davils.kortex.addon.authservice.internal.login.LoginRules
import com.davils.kortex.addon.authservice.internal.login.PresentedFactor
import com.davils.kortex.addon.authservice.internal.login.StepUpResult
import com.davils.kortex.addon.authservice.internal.login.StepUps
import com.davils.kortex.addon.authservice.internal.session.Session
import com.davils.krypt.core.SecretText
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlin.time.Duration.Companion.minutes

private const val PHRASE: String = LoginBench.PHRASE
private const val LABEL: String = "Key"
private const val SECRET_LENGTH: Int = 52
private const val GUESSES: Int = 7
private const val JONAS: String = "jonas"
private val required: LoginRules = rulesOf(isSecondFactorRequired = true)

private suspend fun bench(block: suspend (LoginBench) -> Unit) {
    AuthDatabase(Servers.shared()).migrated { database -> block(LoginBench.of(database)) }
}

private fun LoginBench.enrollments(rules: LoginRules = rulesOf()): Enrollments =
    Enrollments(database = tenants, tools = tools, rules = rules)

private suspend fun LoginBench.session(name: String = LoginBench.NAME): Session {
    val signed = login(password = PHRASE, name = name)
    return signed.shouldBeInstanceOf<LoginResult.SignedIn>().session
}

private suspend fun LoginBench.offer(holder: Holder): EnrollmentResult.PasskeyOffered {
    val offered = enrollments().beginPasskey(tenant = tenantId, holder = holder, origin = origin)
    return offered.orThrow().shouldBeInstanceOf<EnrollmentResult.PasskeyOffered>()
}

private suspend fun LoginBench.confirm(
    holder: Holder,
    key: SoftKey,
    offer: EnrollmentResult.PasskeyOffered,
    token: SecretText = offer.token,
    label: String = LABEL,
): EnrollmentResult {
    val created = CreatedPasskey(token, key.create(offer.request.challenge), label)
    val outcome = enrollments().confirmPasskey(tenant = tenantId, holder = holder, created = created, origin = origin)
    return outcome.orThrow()
}

private suspend fun LoginBench.stepUp(session: Session, token: SecretText, factor: PresentedFactor): StepUpResult {
    val steps = StepUps(database = tenants, tools = tools, rules = rulesOf())
    val outcome = steps.confirm(
        tenant = tenantId,
        session = session,
        token = token,
        factor = factor,
        origin = origin,
    )
    return outcome.orThrow()
}

class FactorsTest : FunSpec({
    context("a new passkey") {
        test("needs the offer it was made for, given to the same user, and a name") {
            bench { bench ->
                bench.account()
                bench.account(name = JONAS)
                val holder = Holder.Signed(bench.session())
                val key = SoftKey.generate(bench.tools.crypto)
                val offer = bench.offer(holder)
                val foreign = bench.offer(Holder.Signed(bench.session(JONAS)))
                listOf(SecretText.of("x"), bench.tools.tokens.next(), foreign.token).forEach { token ->
                    bench.confirm(holder = holder, key = key, offer = offer, token = token) shouldBe
                        EnrollmentResult.Refused
                }
                bench.confirm(holder = holder, key = key, offer = foreign) shouldBe EnrollmentResult.Refused
                bench.confirm(holder = holder, key = key, offer = offer, label = " ") shouldBe EnrollmentResult.Refused
                bench.confirm(holder, key, offer).shouldBeInstanceOf<EnrollmentResult.Enrolled>()
            }
        }

        test("signs a user in who had to set one up during the login, once") {
            bench { bench ->
                bench.account()
                val needed = bench.login(PHRASE, required).shouldBeInstanceOf<LoginResult.EnrollmentNeeded>()
                val holder = Holder.Pending(needed.token)
                val offers = List(2) { bench.offer(holder) }
                val results = offers.map { offer ->
                    bench.confirm(holder, SoftKey.generate(bench.tools.crypto), offer)
                }
                val enrolled = results.first().shouldBeInstanceOf<EnrollmentResult.Enrolled>()
                enrolled.signedIn?.run { session.assurance } shouldBe Assurance.PhishingResistant
                results.last() shouldBe EnrollmentResult.Refused
            }
        }
    }

    context("an authenticator app") {
        test("is offered with the digest the service chose") {
            bench { bench ->
                bench.account()
                val rules = LoginRules(party = required.party, totp = TotpDigest.Sha256)
                val offered = bench.enrollments(rules).beginTotp(
                    tenant = bench.tenantId,
                    holder = Holder.Signed(bench.session()),
                    label = LABEL,
                    origin = bench.origin,
                )
                val offer = offered.orThrow().shouldBeInstanceOf<EnrollmentResult.TotpOffered>()
                offer.digest shouldBe TotpDigest.Sha256
                offer.secret.reveal { text -> text.size } shouldBe SECRET_LENGTH
            }
        }
    }

    context("one of two factors") {
        test("can go although one is required, and the recovery codes stay with the other") {
            bench { bench ->
                val account = bench.account()
                val key = SoftKey.generate(bench.tools.crypto)
                val holder = Holder.Signed(bench.session())
                bench.confirm(holder, key, bench.offer(holder)).shouldBeInstanceOf<EnrollmentResult.Enrolled>()
                bench.authenticator(account)
                val needed = bench.login(PHRASE).shouldBeInstanceOf<LoginResult.FactorNeeded>()
                val signed = bench.confirm(needed.token, Method.Totp, bench.code())
                val strong = signed.shouldBeInstanceOf<LoginResult.SignedIn>().session
                val removed = bench.enrollments(required).remove(
                    tenant = bench.tenantId,
                    holder = Holder.Signed(strong),
                    factor = EnrolledFactor.Key(key.credential),
                    origin = bench.origin,
                )
                removed.orThrow() shouldBe EnrollmentResult.Removed
                val left = bench.login(PHRASE).shouldBeInstanceOf<LoginResult.FactorNeeded>()
                left.methods shouldBe setOf(Method.Totp, Method.Recovery)
            }
        }
    }

    context("a proof before something delicate") {
        test("is the password for a user without a factor, and belongs to the session it began in") {
            bench { bench ->
                bench.account()
                bench.authenticator(bench.account(name = JONAS))
                val session = bench.session()
                val steps = StepUps(database = bench.tenants, tools = bench.tools, rules = rulesOf())
                val begun = steps.begin(tenant = bench.tenantId, session = session, origin = bench.origin).orThrow()
                begun.methods shouldBe setOf(Method.Password)
                val needed = bench.login(password = PHRASE, name = JONAS).shouldBeInstanceOf<LoginResult.FactorNeeded>()
                val signed = bench.confirm(needed.token, Method.Totp, bench.code())
                val other = signed.shouldBeInstanceOf<LoginResult.SignedIn>().session
                bench.clock.advance(1.minutes)
                val factor = PresentedFactor.Code(Method.Totp, bench.code())
                listOf(begun.token, SecretText.of("x"), bench.tools.tokens.next()).forEach { token ->
                    bench.stepUp(other, token, factor) shouldBe StepUpResult.Refused
                }
            }
        }

        test("cannot be guessed with passwords") {
            bench { bench ->
                bench.account()
                val session = bench.session()
                val steps = StepUps(database = bench.tenants, tools = bench.tools, rules = rulesOf())
                val results = List(GUESSES) {
                    val outcome = steps.confirmPassword(
                        tenant = bench.tenantId,
                        session = session,
                        password = SecretText.of("another phrase"),
                        origin = bench.origin,
                    )
                    outcome.orThrow()
                }
                results.first() shouldBe StepUpResult.Refused
                results.last().shouldBeInstanceOf<StepUpResult.Throttled>()
            }
        }
    }
})
