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
import com.davils.kortex.addon.authservice.fixture.AuthDatabase
import com.davils.kortex.addon.authservice.fixture.LoginBench
import com.davils.kortex.addon.authservice.fixture.Servers
import com.davils.kortex.addon.authservice.fixture.SoftKey
import com.davils.kortex.addon.authservice.fixture.orThrow
import com.davils.kortex.addon.authservice.fixture.rulesOf
import com.davils.kortex.addon.authservice.internal.factor.Method
import com.davils.kortex.addon.authservice.internal.login.LoginResult
import com.davils.kortex.addon.authservice.internal.login.PresentedFactor
import com.davils.kortex.addon.authservice.internal.login.StepUpResult
import com.davils.kortex.addon.authservice.internal.login.StepUps
import com.davils.kortex.addon.authservice.internal.session.Session
import com.davils.krypt.core.SecretText
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

private const val PHRASE: String = LoginBench.PHRASE
private const val CODES: Int = 10
private const val FREE: Int = 5
private const val WRONG: String = "000000"
private const val PHONE: String = "Phone"
private const val LONGEST_LABEL: Int = 100

private suspend fun bench(block: suspend (LoginBench) -> Unit) {
    AuthDatabase(Servers.shared()).migrated { database -> block(LoginBench.of(database)) }
}

private fun LoginBench.enrollments(isRequired: Boolean = false): Enrollments = Enrollments(
    database = tenants,
    tools = tools,
    rules = rulesOf(isSecondFactorRequired = isRequired),
)

private fun LoginBench.stepUps(): StepUps = StepUps(database = tenants, tools = tools, rules = rulesOf())

private suspend fun LoginBench.signedIn(): Session = login(PHRASE).session()

private fun LoginResult.session(): Session = shouldBeInstanceOf<LoginResult.SignedIn>().session

private fun EnrollmentResult.codes(): List<String> = shouldBeInstanceOf<EnrollmentResult.Enrolled>().recoveryCodes

private fun StepUpResult.session(): Session = shouldBeInstanceOf<StepUpResult.Raised>().session

private suspend fun LoginBench.beginTotp(holder: Holder, label: String = PHONE): EnrollmentResult {
    val outcome = enrollments().beginTotp(tenant = tenantId, holder = holder, label = label, origin = origin)
    return outcome.orThrow()
}

private suspend fun LoginBench.confirmTotp(holder: Holder, code: String): EnrollmentResult {
    val outcome = enrollments().confirmTotp(tenant = tenantId, holder = holder, code = code, origin = origin)
    return outcome.orThrow()
}

private suspend fun LoginBench.beginPasskey(holder: Holder): EnrollmentResult {
    val outcome = enrollments().beginPasskey(tenant = tenantId, holder = holder, origin = origin)
    return outcome.orThrow()
}

private suspend fun LoginBench.confirmPasskey(
    holder: Holder,
    key: SoftKey,
    offer: EnrollmentResult.PasskeyOffered,
    from: String = SoftKey.ORIGIN,
): EnrollmentResult {
    val created = CreatedPasskey(offer.token, key.create(offer.request.challenge, from), PHONE)
    val outcome = enrollments().confirmPasskey(tenant = tenantId, holder = holder, created = created, origin = origin)
    return outcome.orThrow()
}

private suspend fun LoginBench.passkey(session: Session): SoftKey {
    val key = SoftKey.generate(tools.crypto)
    val holder = Holder.Signed(session)
    val offer = beginPasskey(holder).shouldBeInstanceOf<EnrollmentResult.PasskeyOffered>()
    confirmPasskey(holder, key, offer).shouldBeInstanceOf<EnrollmentResult.Enrolled>()
    return key
}

private suspend fun LoginBench.remove(
    session: Session,
    factor: EnrolledFactor,
    isRequired: Boolean = false,
): EnrollmentResult {
    val outcome = enrollments(isRequired).remove(
        tenant = tenantId,
        holder = Holder.Signed(session),
        factor = factor,
        origin = origin,
    )
    return outcome.orThrow()
}

private suspend fun LoginBench.beginStepUp(session: Session): LoginResult.FactorNeeded {
    val outcome = stepUps().begin(tenant = tenantId, session = session, origin = origin)
    return outcome.orThrow()
}

private suspend fun LoginBench.stepUp(session: Session, token: SecretText, factor: PresentedFactor): StepUpResult {
    val outcome = stepUps().confirm(
        tenant = tenantId,
        session = session,
        token = token,
        factor = factor,
        origin = origin,
    )
    return outcome.orThrow()
}

class EnrollmentsTest : FunSpec({
    context("an authenticator app") {
        test("counts once its first code is right, and gives ten recovery codes") {
            bench { bench ->
                bench.account(email = "miriam@example.org")
                val holder = Holder.Signed(bench.signedIn())
                val offer = bench.beginTotp(holder).shouldBeInstanceOf<EnrollmentResult.TotpOffered>()
                bench.confirmTotp(holder, WRONG) shouldBe EnrollmentResult.Refused
                bench.login(PHRASE).shouldBeInstanceOf<LoginResult.SignedIn>()
                val enrolled = bench.confirmTotp(holder, bench.codeOf(offer.secret))
                val codes = enrolled.codes()
                codes.toSet().size shouldBe CODES
                val needed = bench.login(PHRASE).shouldBeInstanceOf<LoginResult.FactorNeeded>()
                needed.passkey shouldBe null
                bench.confirm(needed.token, Method.Recovery, codes.first()).shouldBeInstanceOf<LoginResult.SignedIn>()
                bench.mailed().count { (kind, _) -> kind == "factor-added" } shouldBe 1
                bench.beginTotp(holder, " ") shouldBe EnrollmentResult.StepUpNeeded
            }
        }

        test("replaces an unfinished one and is refused without a name") {
            bench { bench ->
                bench.account()
                val holder = Holder.Signed(bench.signedIn())
                val first = bench.beginTotp(holder).shouldBeInstanceOf<EnrollmentResult.TotpOffered>()
                val second = bench.beginTotp(holder).shouldBeInstanceOf<EnrollmentResult.TotpOffered>()
                listOf("", "a\u0000", "a".repeat(LONGEST_LABEL + 1)).forEach { label ->
                    bench.beginTotp(holder, label) shouldBe EnrollmentResult.Refused
                }
                bench.confirmTotp(holder, bench.codeOf(first.secret)) shouldBe EnrollmentResult.Refused
                bench.confirmTotp(holder, bench.codeOf(second.secret)).shouldBeInstanceOf<EnrollmentResult.Enrolled>()
            }
        }

        test("signs a user in who had to set one up during the login") {
            bench { bench ->
                bench.account()
                val needed = bench.login(PHRASE, rulesOf(isSecondFactorRequired = true))
                val holder = Holder.Pending(needed.shouldBeInstanceOf<LoginResult.EnrollmentNeeded>().token)
                val offer = bench.beginTotp(holder).shouldBeInstanceOf<EnrollmentResult.TotpOffered>()
                val enrolled = bench.confirmTotp(holder, bench.codeOf(offer.secret))
                val signedIn = enrolled.shouldBeInstanceOf<EnrollmentResult.Enrolled>().signedIn
                signedIn.shouldNotBeNull().session.assurance shouldBe Assurance.Multiple
                bench.beginTotp(holder) shouldBe EnrollmentResult.Refused
            }
        }

        test("cannot be added to an account that has one by somebody who only knows the password") {
            bench { bench ->
                bench.authenticator(bench.account())
                val needed = bench.login(PHRASE).shouldBeInstanceOf<LoginResult.FactorNeeded>()
                val holder = Holder.Pending(needed.token)
                bench.beginTotp(holder) shouldBe EnrollmentResult.StepUpNeeded
                bench.beginPasskey(holder) shouldBe EnrollmentResult.StepUpNeeded
                bench.beginTotp(Holder.Pending(bench.tools.tokens.next())) shouldBe EnrollmentResult.Refused
                bench.beginTotp(Holder.Pending(SecretText.of("x"))) shouldBe EnrollmentResult.Refused
            }
        }
    }

    context("a passkey") {
        test("signs in without a password and resists phishing") {
            bench { bench ->
                val account = bench.account()
                val key = bench.passkey(bench.signedIn())
                val started = bench.logins().startWithPasskey(bench.tenantId, bench.origin)
                val needed = started.orThrow().shouldBeInstanceOf<LoginResult.FactorNeeded>()
                val challenge = needed.passkey.shouldNotBeNull().challenge
                bench.confirm(needed.token, key.sign(challenge)) shouldBe LoginResult.Refused
                bench.confirm(needed.token, key.sign(challenge, Uuid.random())) shouldBe LoginResult.Refused
                val fake = key.sign(challenge, account, "https://examp1e.org")
                bench.confirm(needed.token, fake) shouldBe LoginResult.Refused
                val used = key.sign(challenge, account)
                val signed = bench.confirm(needed.token, used).shouldBeInstanceOf<LoginResult.SignedIn>()
                signed.session.assurance shouldBe Assurance.PhishingResistant
                signed.session.account shouldBe account
                bench.confirm(needed.token, used) shouldBe LoginResult.Refused
            }
        }

        test("is the second factor after a password, for one of several windows") {
            bench { bench ->
                bench.account()
                val key = bench.passkey(bench.signedIn())
                val needed = bench.login(PHRASE).shouldBeInstanceOf<LoginResult.FactorNeeded>()
                val request = needed.passkey.shouldNotBeNull()
                request.credentials shouldBe listOf(key.credential)
                val assertion = key.sign(request.challenge)
                val results = coroutineScope {
                    val windows = List(2) { async { bench.confirm(needed.token, assertion) } }
                    windows.awaitAll()
                }
                results.count { result -> result is LoginResult.SignedIn } shouldBe 1
            }
        }

        test("belongs to one account and to the challenge it was made for") {
            bench { bench ->
                bench.account()
                val holder = Holder.Signed(bench.signedIn())
                val key = SoftKey.generate(bench.tools.crypto)
                val offer = bench.beginPasskey(holder).shouldBeInstanceOf<EnrollmentResult.PasskeyOffered>()
                val other = bench.beginPasskey(holder).shouldBeInstanceOf<EnrollmentResult.PasskeyOffered>()
                val mixed = EnrollmentResult.PasskeyOffered(
                    token = offer.token,
                    user = offer.user,
                    name = offer.name,
                    request = other.request,
                    expiresAt = offer.expiresAt,
                )
                bench.confirmPasskey(holder, key, mixed) shouldBe EnrollmentResult.Refused
                val fake = bench.confirmPasskey(holder = holder, key = key, offer = offer, from = "https://examp1e.org")
                fake shouldBe EnrollmentResult.Refused
                bench.confirmPasskey(holder, key, offer).shouldBeInstanceOf<EnrollmentResult.Enrolled>()
                bench.confirmPasskey(holder, key, offer) shouldBe EnrollmentResult.StepUpNeeded
            }
        }
    }

    context("a proof before something delicate") {
        test("is needed again after ten minutes and given with the second factor") {
            bench { bench ->
                val account = bench.account()
                val session = bench.signedIn()
                bench.clock.advance(10.minutes + 1.seconds)
                bench.beginPasskey(Holder.Signed(session)) shouldBe EnrollmentResult.StepUpNeeded
                val fresh = bench.stepUps().confirmPassword(
                    tenant = bench.tenantId,
                    session = session,
                    password = SecretText.of(PHRASE),
                    origin = bench.origin,
                )
                val raised = fresh.orThrow().session()
                raised.assurance shouldBe Assurance.Single
                val key = bench.passkey(raised)
                val begun = bench.beginStepUp(raised)
                val assertion = key.sign(begun.passkey.shouldNotBeNull().challenge, account)
                val strong = bench.stepUp(raised, begun.token, PresentedFactor.Key(assertion))
                val proven = strong.session()
                proven.assurance shouldBe Assurance.PhishingResistant
                bench.stepUp(raised, begun.token, PresentedFactor.Key(assertion)) shouldBe StepUpResult.Refused
                bench.beginTotp(Holder.Signed(proven)).shouldBeInstanceOf<EnrollmentResult.TotpOffered>()
            }
        }

        test("is not given with the password once there is a second factor, nor by guessing") {
            bench { bench ->
                bench.authenticator(bench.account())
                val needed = bench.login(PHRASE).shouldBeInstanceOf<LoginResult.FactorNeeded>()
                val signed = bench.confirm(needed.token, Method.Totp, bench.code())
                val session = signed.shouldBeInstanceOf<LoginResult.SignedIn>().session
                val refused = bench.stepUps().confirmPassword(
                    tenant = bench.tenantId,
                    session = session,
                    password = SecretText.of(PHRASE),
                    origin = bench.origin,
                )
                refused.orThrow() shouldBe StepUpResult.Refused
                val begun = bench.beginStepUp(session)
                val guess = PresentedFactor.Code(Method.Totp, WRONG)
                val results = List(FREE + 1) { bench.stepUp(session, begun.token, guess) }
                results.count { result -> result is StepUpResult.Throttled } shouldBe 2
            }
        }
    }

    context("a factor the user has") {
        test("can be removed, and the recovery codes go with the last one") {
            bench { bench ->
                bench.account()
                val key = bench.passkey(bench.signedIn())
                val needed = bench.login(PHRASE).shouldBeInstanceOf<LoginResult.FactorNeeded>()
                val assertion = key.sign(needed.passkey.shouldNotBeNull().challenge)
                val signed = bench.confirm(needed.token, assertion).shouldBeInstanceOf<LoginResult.SignedIn>()
                val factor = EnrolledFactor.Key(key.credential)
                bench.remove(signed.session, EnrolledFactor.Totp(Uuid.random())) shouldBe EnrollmentResult.Refused
                bench.remove(signed.session, factor, isRequired = true) shouldBe EnrollmentResult.LastFactor
                val renewed = bench.enrollments().renewRecovery(
                    tenant = bench.tenantId,
                    holder = Holder.Signed(signed.session),
                    origin = bench.origin,
                )
                renewed.orThrow().codes().size shouldBe CODES
                bench.remove(signed.session, factor) shouldBe EnrollmentResult.Removed
                bench.login(PHRASE).shouldBeInstanceOf<LoginResult.SignedIn>()
                val none = bench.enrollments().renewRecovery(
                    tenant = bench.tenantId,
                    holder = Holder.Signed(signed.session),
                    origin = bench.origin,
                )
                none.orThrow() shouldBe EnrollmentResult.Refused
                bench.mailed().shouldBeEmpty()
            }
        }
    }
})
