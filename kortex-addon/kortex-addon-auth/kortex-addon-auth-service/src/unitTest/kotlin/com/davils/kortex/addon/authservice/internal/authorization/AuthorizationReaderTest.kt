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

package com.davils.kortex.addon.authservice.internal.authorization

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.addon.authguard.Assurance
import com.davils.kortex.addon.authservice.GrantKind
import com.davils.kortex.addon.authservice.OAuthClient
import com.davils.kortex.addon.authservice.internal.oauth.OAuthErrorCode
import com.davils.kortex.addon.authservice.internal.oauth.Parameters
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import kotlin.time.Duration.Companion.minutes

private const val CALLBACK: String = "https://shop.example.org/callback"
private const val CHALLENGE: String = "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM"
private const val METHOD: String = "code_challenge_method"
private const val REDIRECT: String = "redirect_uri"
private const val AGE: String = "max_age"
private const val STATE: String = "state"
private const val SCOPE: String = "scope"
private const val AUDIENCE: String = "audience"
private const val OPENID: String = "openid"
private const val NAME: String = "The shop"
private const val ID: String = "shop"
private const val ORDERS: String = "orders"
private const val LONGEST: Int = 1_000
private val client: OAuthClient = OAuthClient(
    id = ID,
    name = NAME,
    allowedRedirects = listOf(CALLBACK),
    allowedScopes = setOf(OPENID, "profile"),
    allowedAudiences = setOf(ORDERS),
)
private val asked: Map<String, String> = mapOf(
    "response_type" to "code",
    REDIRECT to CALLBACK,
    "code_challenge" to CHALLENGE,
    METHOD to "S256",
)

private fun read(
    changed: Map<String, String> = emptyMap(),
    of: OAuthClient = client,
    isPushed: Boolean = false,
): Outcome<AuthorizationRequest, AuthorizationRefusal> =
    AuthorizationReader(of).read(Parameters((asked + changed).toList()), isPushed)

private fun codeOf(changed: Map<String, String>, of: OAuthClient = client): OAuthErrorCode? {
    val refusal = read(changed, of).failureOrNull()
    return refusal?.run { error.code }
}

private fun readable(changed: Map<String, String> = emptyMap()): AuthorizationRequest {
    val request = read(changed).getOrNull()
    return request.shouldNotBeNull()
}

private fun refused(outcome: Outcome<AuthorizationRequest, AuthorizationRefusal>): AuthorizationRefusal {
    val refusal = outcome.failureOrNull()
    return refusal.shouldNotBeNull()
}

class AuthorizationReaderTest : FunSpec({
    context("the request of an app") {
        test("is read with everything it says and what the client has otherwise") {
            val bare = readable()
            bare.audiences shouldBe setOf(ORDERS)
            bare.maximumAge shouldBe null
            bare.prompts shouldBe emptySet()
            bare.assurance shouldBe null
            val said = mapOf(
                AGE to "60",
                STATE to "a",
                "nonce" to "b",
                "login_hint" to "miriam",
                "prompt" to "login",
                "acr_values" to "unheard ${Assurance.Multiple.reference}",
                SCOPE to OPENID,
                AUDIENCE to ORDERS,
                "response_mode" to "query",
            )
            val full = readable(said)
            full.maximumAge shouldBe 1.minutes
            full.loginHint shouldBe "miriam"
            full.assurance shouldBe Assurance.Multiple
            full.scopes shouldBe setOf(OPENID)
        }

        test("is refused without sending the user anywhere when the address is not one of the client") {
            val twice = Parameters((asked + (STATE to "a")).toList() + (STATE to "b"))
            val refusals = listOf(
                read(mapOf(REDIRECT to "")),
                read(mapOf(REDIRECT to "https://evil.example")),
                AuthorizationReader(client).read(twice, isPushed = false),
            )
            refusals.forEach { refusal -> refused(refusal).redirect shouldBe null }
        }

        test("is refused at the address of the client when it asks for something else") {
            mapOf(
                mapOf("request" to "signed") to OAuthErrorCode.RequestNotSupported,
                mapOf("response_type" to "token") to OAuthErrorCode.UnsupportedResponseType,
                mapOf("response_mode" to "fragment") to OAuthErrorCode.InvalidRequest,
                mapOf(METHOD to "plain") to OAuthErrorCode.InvalidRequest,
                mapOf("code_challenge" to "") to OAuthErrorCode.InvalidRequest,
                mapOf(SCOPE to "openid orders.read") to OAuthErrorCode.InvalidScope,
                mapOf(AUDIENCE to "payment") to OAuthErrorCode.InvalidTarget,
                mapOf("prompt" to "unheard") to OAuthErrorCode.InvalidRequest,
                mapOf(AGE to "-1") to OAuthErrorCode.InvalidRequest,
                mapOf(AGE to "soon") to OAuthErrorCode.InvalidRequest,
                mapOf(AGE to "${Int.MAX_VALUE + 1L}") to OAuthErrorCode.InvalidRequest,
            ).forEach { (changed, code) -> codeOf(changed) shouldBe code }
            val machine = OAuthClient(
                id = ORDERS,
                name = "Orders",
                allowedGrants = setOf(GrantKind.ClientCredentials),
                allowedRedirects = listOf(CALLBACK),
            )
            codeOf(emptyMap(), machine) shouldBe OAuthErrorCode.UnauthorizedClient
        }

        test("keeps its texts short, at the limit and one past it") {
            val longest = "a".repeat(LONGEST)
            codeOf(mapOf(STATE to longest)) shouldBe null
            val refusal = refused(read(mapOf(STATE to longest + "b")))
            refusal.error.code shouldBe OAuthErrorCode.InvalidRequest
            refusal.state shouldBe longest
        }

        test("has to be pushed when the client demands it") {
            val pushing = OAuthClient(
                id = ID,
                name = NAME,
                isPushRequired = true,
                allowedRedirects = listOf(CALLBACK),
            )
            codeOf(emptyMap(), pushing) shouldBe OAuthErrorCode.InvalidRequest
            val pushed = read(of = pushing, isPushed = true)
            pushed.getOrNull()?.redirect shouldBe CALLBACK
        }
    }
})
