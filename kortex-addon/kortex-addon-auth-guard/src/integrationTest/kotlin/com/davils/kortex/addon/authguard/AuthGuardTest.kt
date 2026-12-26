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

package com.davils.kortex.addon.authguard

import com.davils.kollect.core.health.HealthStatus
import com.davils.kore.core.failure.attempted
import com.davils.kore.core.principal.principal
import com.davils.kore.core.principal.withPrincipal
import com.davils.kortex.addon.authguard.api.client.AgentsChangeClient
import com.davils.kortex.addon.authguard.api.operation.AgentsListChangesResult
import com.davils.kortex.addon.authguard.fixture.GuardBench
import com.davils.kortex.addon.authguard.fixture.Issuer
import com.davils.kortex.addon.authguard.permission.DecisionReason
import com.davils.krypt.jose.JsonValue
import io.kotest.assertions.nondeterministic.eventually
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.ints.shouldBeLessThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.io.encoding.Base64
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val DONE: Int = 204
private const val REFUSED: Int = 401
private const val FORBIDDEN: Int = 403
private const val MANY: Int = 5
private const val KEYS: String = "keys"
private const val TOKENS: String = "tokens"
private const val OTHER: String = "${Issuer.ADDRESS}/other"
private const val FEW: Int = 3
private const val HMAC: String = "HmacSHA256"
private const val SITE: String = "https://orders.example.org"

private suspend fun GuardBench.ready() {
    eventually(10.seconds) { call(issuer.token()) shouldBe DONE }
}

private val encoded: Base64 = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)

private fun withPayload(token: String, payload: String): String {
    val [header, _, signature] = token.split('.')
    return "$header.${encoded.encode(payload.encodeToByteArray())}.$signature"
}

private fun unsigned(token: String, algorithm: String): String {
    val header = """{"alg":"$algorithm","typ":"at+jwt","kid":"first"}"""
    return "${encoded.encode(header.encodeToByteArray())}.${token.split('.')[1]}"
}

private fun sealed(token: String, key: ByteArray): String {
    val content = unsigned(token, algorithm = "HS256")
    val mac = Mac.getInstance(HMAC)
    mac.init(SecretKeySpec(key, HMAC))
    return "$content.${encoded.encode(mac.doFinal(content.encodeToByteArray()))}"
}

class AuthGuardTest : FunSpec({
    context("a token") {
        test("names the user, the app and how the user signed in") {
            GuardBench.open { bench ->
                bench.ready()
                val caller = bench.last
                caller.subject shouldBe Issuer.USER
                caller.tenant shouldBe Issuer.TENANT
                caller.isUser shouldBe true
                caller.client shouldBe Issuer.CLIENT
                caller.scopes shouldBe setOf("orders.read")
                caller.session shouldBe Issuer.SESSION
                caller.assurance shouldBe Assurance.Single
                caller.authenticatedAt?.epochSeconds shouldBe 1
                caller.agents.shouldBeEmpty()
                bench.guard.caller() shouldBe null
            }
        }

        test("of a service names no user") {
            GuardBench.open { bench ->
                bench.ready()
                bench.call(bench.issuer.token(facts = Issuer.service)) shouldBe DONE
                bench.last.isUser shouldBe false
                bench.last.session shouldBe null
                bench.last.assurance shouldBe null
                bench.last.authenticatedAt shouldBe null
            }
        }

        test("of a user stays one of a user when this agent does not know how strong the login was") {
            GuardBench.open { bench ->
                bench.ready()
                val stronger = Issuer.user + ("acr" to JsonValue.Text("urn:example:retina"))
                bench.call(bench.issuer.token(facts = stronger)) shouldBe DONE
                bench.last.isUser shouldBe true
                bench.last.assurance shouldBe null
            }
        }

        test("is refused unless the auth service signed it for this agent and it is still valid") {
            GuardBench.open { bench ->
                bench.ready()
                val issuer = bench.issuer
                val own = issuer.token()
                val refused = listOf(
                    issuer.token(lifetime = (-2).minutes),
                    issuer.token(party = "https://evil.example.org/auth/acme"),
                    issuer.token(party = OTHER),
                    issuer.token(party = "${Issuer.ADDRESS}/../acme"),
                    issuer.token(audiences = listOf(Issuer.FRIEND)),
                    issuer.token(type = "JWT"),
                    issuer.token(key = issuer.stranger()),
                    issuer.token(facts = emptyMap()),
                    issuer.token(isDated = false),
                    own.dropLast(MANY),
                    own.substringBeforeLast('.') + ".",
                    "no token",
                    withPayload(token = own, payload = "no json"),
                    withPayload(token = own, payload = """{"iss":1}"""),
                    withPayload(token = own, payload = """{"sub":"ada"}"""),
                    "a".repeat(MANY * 1_000),
                )
                refused.map { token -> bench.call(token) } shouldBe refused.map { REFUSED }
                bench.call(token = null) shouldBe REFUSED
            }
        }

        test("is refused when it names a way to sign that needs no private key") {
            GuardBench.open { bench ->
                bench.ready()
                val own = bench.issuer.token()
                val keys = bench.issuer.published()
                val forged = listOf("none", "None", "ES256").map { name ->
                    "${unsigned(token = own, algorithm = name)}."
                }
                val confused = keys.map { key -> sealed(own, key) }
                (forged + confused).forEach { token -> bench.call(token) shouldBe REFUSED }
                bench.call(own) shouldBe DONE
            }
        }

        test("that is known ends when its time is over") {
            GuardBench.open { bench ->
                bench.ready()
                val token = bench.issuer.token(lifetime = 2.seconds)
                bench.call(token) shouldBe DONE
                eventually(5.seconds) { bench.call(token) shouldBe REFUSED }
            }
        }

        test("may be for a name of its own instead of the one of the service") {
            GuardBench.open(configure = { audience = SITE }) { bench ->
                eventually(10.seconds) { bench.call(bench.issuer.token(audiences = listOf(SITE))) shouldBe DONE }
                bench.call(bench.issuer.token()) shouldBe REFUSED
            }
        }

        test("does not do what its scopes do not cover") {
            GuardBench.open { bench ->
                bench.ready()
                val scope = Issuer.user + ("scope" to JsonValue.Text("orders.write"))
                bench.call(bench.issuer.token(facts = scope)) shouldBe FORBIDDEN
                bench.call(bench.issuer.token(facts = Issuer.user - "scope")) shouldBe FORBIDDEN
            }
        }
    }

    context("the auth service") {
        test("ends a token by its session, its grant, its user, its app and its tenant") {
            val ends = listOf(
                "session" to Issuer.SESSION,
                "grant" to Issuer.GRANT,
                "account" to Issuer.USER,
                "client" to Issuer.CLIENT,
                "tenant" to Issuer.TENANT,
            )
            ends.forEach { (kind, subject) ->
                GuardBench.open { bench ->
                    bench.ready()
                    repeat(MANY) { number -> bench.issuer.end(kind = "session", subject = "other-$number") }
                    bench.issuer.end(kind = kind, subject = subject)
                    eventually(5.seconds) { bench.call(bench.issuer.token()) shouldBe REFUSED }
                }
            }
        }

        test("is asked for a tenant once, not for each call or each name somebody makes up") {
            GuardBench.open { bench ->
                bench.ready()
                repeat(MANY) { bench.call(bench.issuer.token()) shouldBe DONE }
                bench.issuer.asked.getValue(Issuer.TENANT) shouldBeLessThan FEW
                val foreign = bench.issuer.token(party = "${Issuer.ADDRESS}/ghost")
                repeat(MANY) { bench.call(foreign) shouldBe REFUSED }
                bench.issuer.asked.getValue("ghost") shouldBe 1
            }
        }

        test("changes its keys, and what the former key signed is refused at once") {
            GuardBench.open { bench ->
                bench.ready()
                val former = bench.issuer.token()
                bench.call(former) shouldBe DONE
                bench.issuer.rotate()
                bench.issuer.end(kind = KEYS, subject = TOKENS)
                eventually(4.seconds) { bench.call(former) shouldBe REFUSED }
                bench.call(bench.issuer.token()) shouldBe DONE
            }
        }

        test("is believed only with keys this agent can read") {
            GuardBench.open(prepare = { issuer -> issuer.strangeKeys = "{}" }) { bench ->
                eventually(10.seconds) { bench.health() shouldBe HealthStatus.Up }
                bench.call(bench.issuer.token()) shouldBe REFUSED
                bench.issuer.isBroken = true
                bench.call(bench.issuer.token(party = OTHER)) shouldBe REFUSED
            }
            GuardBench.open { bench ->
                bench.ready()
                bench.issuer.strangeKeys = "no keys"
                bench.issuer.end(kind = KEYS, subject = TOKENS, tenant = "other")
                bench.issuer.end(kind = KEYS, subject = TOKENS)
                eventually(5.seconds) { bench.call(bench.issuer.token()) shouldBe REFUSED }
            }
        }

        test("may be away for a while, and then nobody is let in until it is back") {
            GuardBench.open(configure = { outageTime = 10.seconds }) { bench ->
                bench.ready()
                val seen = bench.events()
                bench.issuer.isBroken = true
                bench.call(bench.issuer.token()) shouldBe DONE
                eventually(15.seconds) { bench.call(bench.issuer.token()) shouldBe REFUSED }
                bench.health() shouldBe HealthStatus.Down
                eventually(15.seconds) { seen shouldContain AuthGuardEvent.Outdated }
                seen.clear()
                bench.issuer.isBroken = false
                bench.ready()
                eventually(15.seconds) { seen shouldContain AuthGuardEvent.Current }
            }
        }
    }

    context("a call of another agent") {
        test("asks once for a token that acts for the user") {
            GuardBench.open(work = { guard -> guard.tokenFor(Issuer.FRIEND) shouldBe "for payment" }) { bench ->
                bench.ready()
                val token = bench.issuer.token()
                repeat(MANY) { bench.call(token) shouldBe DONE }
                bench.issuer.requests.count { request -> request.subjectToken == token } shouldBe 1
            }
        }

        test("gets no token for an agent the auth service does not let it call") {
            val told = mutableListOf<Boolean>()
            GuardBench.open(work = { guard ->
                told += attempted { guard.tokenFor("vault") }.isFailure
            }) { bench ->
                bench.ready()
                told.last() shouldBe true
            }
        }

        test("carries the token of the agent that calls") {
            GuardBench.open { bench ->
                bench.ready()
                val guard = bench.guard
                val api = guard.api(service = Issuer.NAME, audience = Issuer.FRIEND)
                val answer = guard.asItself(Issuer.TENANT) { AgentsChangeClient(api).listChanges() }
                answer.shouldBeInstanceOf<AgentsListChangesResult.Ok>()
                "$guard ${guard.permissions}" shouldBe "AuthGuardSession Permissions"
            }
        }

        test("acts for the agent itself where it says so, and for nobody outside of a call") {
            GuardBench.open { bench ->
                bench.ready()
                bench.guard.tokenFor(Issuer.FRIEND) shouldBe null
                withPrincipal(principal(Issuer.FRIEND) { }) {
                    bench.guard.tokenFor(Issuer.FRIEND) shouldBe null
                    val decision = bench.guard.permissions.check("orders.close")
                    decision.reason shouldBe DecisionReason.Anonymous
                }
                val guard = bench.guard
                val own = guard.asItself(Issuer.TENANT) { guard.tokenFor(Issuer.FRIEND) }
                own shouldBe "for payment"
                val request = bench.issuer.requests.last()
                request.subjectToken shouldBe null
            }
        }
    }
})
