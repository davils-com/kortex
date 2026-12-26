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
import com.davils.kortex.addon.authservice.fixture.ACCESS
import com.davils.kortex.addon.authservice.fixture.ADDRESS
import com.davils.kortex.addon.authservice.fixture.APPLICATIONS
import com.davils.kortex.addon.authservice.fixture.App
import com.davils.kortex.addon.authservice.fixture.CALLBACK
import com.davils.kortex.addon.authservice.fixture.CANCELLATION
import com.davils.kortex.addon.authservice.fixture.CODE
import com.davils.kortex.addon.authservice.fixture.CREATED
import com.davils.kortex.addon.authservice.fixture.DESCRIPTION
import com.davils.kortex.addon.authservice.fixture.DONE
import com.davils.kortex.addon.authservice.fixture.EMAIL
import com.davils.kortex.addon.authservice.fixture.ERROR
import com.davils.kortex.addon.authservice.fixture.ID
import com.davils.kortex.addon.authservice.fixture.IDENTITY
import com.davils.kortex.addon.authservice.fixture.INVALID
import com.davils.kortex.addon.authservice.fixture.INVALID_GRANT
import com.davils.kortex.addon.authservice.fixture.INVALID_REQUEST
import com.davils.kortex.addon.authservice.fixture.INVALID_SCOPE
import com.davils.kortex.addon.authservice.fixture.INVALID_TARGET
import com.davils.kortex.addon.authservice.fixture.LOCATION
import com.davils.kortex.addon.authservice.fixture.LOGIN
import com.davils.kortex.addon.authservice.fixture.MISSING
import com.davils.kortex.addon.authservice.fixture.OK
import com.davils.kortex.addon.authservice.fixture.ORDERS
import com.davils.kortex.addon.authservice.fixture.REDIRECT
import com.davils.kortex.addon.authservice.fixture.REFRESH
import com.davils.kortex.addon.authservice.fixture.REFUSED
import com.davils.kortex.addon.authservice.fixture.SEE_OTHER
import com.davils.kortex.addon.authservice.fixture.SHOP
import com.davils.kortex.addon.authservice.fixture.STEP
import com.davils.kortex.addon.authservice.fixture.SoftKey
import com.davils.kortex.addon.authservice.fixture.TOKEN
import com.davils.kortex.addon.authservice.fixture.WebBench
import com.davils.kortex.addon.authservice.fixture.claimsOf
import com.davils.kortex.addon.authservice.fixture.decide
import com.davils.kortex.addon.authservice.fixture.headerOf
import com.davils.kortex.addon.authservice.fixture.parameter
import com.davils.kortex.addon.authservice.fixture.parameterOf
import com.davils.kortex.addon.authservice.fixture.request
import com.davils.kortex.addon.authservice.fixture.sent
import com.davils.kortex.addon.authservice.fixture.shop
import com.davils.kortex.addon.authservice.fixture.signedIn
import com.davils.kortex.addon.authservice.fixture.texts
import com.davils.kortex.addon.authservice.fixture.tokensFor
import com.davils.kortex.addon.authservice.fixture.told
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith
import kotlinx.serialization.json.jsonObject
import kotlin.time.Duration.Companion.minutes

private const val LOGIN_REQUIRED: String = "login_required"
private const val STATE: String = "state"
private const val CONSENT: String = "consent"
private const val ADMIN: String = "admin"
private const val WITH_EMAIL: String = "openid email"
private const val PUSHED: String = "request_uri"
private const val PROMPT: String = "prompt"
private const val AUDIENCE: String = "audience"

class WebAuthorizationTest : FunSpec({
    context("a user an app sends to log in") {
        test("comes back with a code, and the app gets tokens that say who it is") {
            WebBench.serve { bench ->
                val account = bench.accounts.account(email = ADDRESS)
                val app = bench.register(shop())
                val browser = bench.signedIn()
                val begun = app.authorize(App.SCOPE to WITH_EMAIL, AUDIENCE to ORDERS, "login_hint" to ADDRESS)
                begun.location shouldStartWith "${SoftKey.ORIGIN}/login?tenant=t-${bench.accounts.tenantId}#"
                val request = begun.request()
                val described = browser.post(DESCRIPTION, sent(TOKEN to request))
                described.text("name") shouldBe "The shop"
                described.text("loginHint") shouldBe ADDRESS
                val decided = browser.decide(request)
                val location = decided.text(LOCATION)
                location shouldStartWith "$CALLBACK?"
                parameterOf(address = location, name = STATE) shouldBe App.STATE
                parameterOf(address = location, name = "iss") shouldBe app.issuer
                browser.decide(request).status shouldBe MISSING
                val tokens = app.exchange(checkNotNull(parameterOf(address = location, name = CODE)))
                tokens.status shouldBe OK
                tokens.headers["Cache-Control"] shouldBe "no-store"
                tokens.text("token_type") shouldBe "Bearer"
                tokens.text("expires_in") shouldBe "300"
                val access = tokens.text(ACCESS)
                headerOf(access).told("typ") shouldBe "at+jwt"
                val claims = claimsOf(access)
                claims.told("iss") shouldBe app.issuer
                claims.told("sub") shouldBe "$account"
                claims.told(App.CLIENT) shouldBe SHOP
                claims.told(App.SCOPE) shouldBe WITH_EMAIL
                claims.texts("aud") shouldBe listOf(ORDERS, app.issuer)
                val identity = claimsOf(tokens.text(IDENTITY))
                identity.told("aud") shouldBe SHOP
                identity.told("nonce") shouldBe App.NONCE
                identity.told("sid") shouldBe claims.told("sid")
                identity.containsKey(EMAIL) shouldBe false
                val user = app.userInfo(access)
                user.text("sub") shouldBe "$account"
                user.text(EMAIL) shouldBe ADDRESS
                user.body.containsKey("preferred_username") shouldBe false
            }
        }

        test("is asked once by an app of somebody else, and can take it back") {
            WebBench.serve { bench ->
                bench.accounts.account()
                val app = bench.register(shop(isTrusted = false))
                val browser = bench.signedIn()
                val request = app.authorize().request()
                browser.decide(request).text(STEP) shouldBe CONSENT
                browser.decide(request, isAllowed = true).text(STEP) shouldBe REDIRECT
                val tokens = app.tokensFor(browser)
                browser.decide(app.authorize(PROMPT to CONSENT).request()).text(STEP) shouldBe CONSENT
                browser.decide(app.authorize(App.SCOPE to WITH_EMAIL).request()).text(STEP) shouldBe CONSENT
                val listed = browser.get(APPLICATIONS).list("applications")
                listed.single().jsonObject.told(ID) shouldBe SHOP
                browser.delete("$APPLICATIONS/$SHOP").status shouldBe DONE
                browser.delete("$APPLICATIONS/$SHOP").status shouldBe MISSING
                browser.get(APPLICATIONS).list("applications") shouldHaveSize 0
                app.refresh(tokens.text(REFRESH)).text(ERROR) shouldBe INVALID_GRANT
                browser.decide(app.authorize().request()).text(STEP) shouldBe CONSENT
            }
        }

        test("goes back without a login when they cancel") {
            WebBench.serve { bench ->
                val app = bench.register(shop())
                val request = app.authorize().request()
                val cancelled = bench.browser().post(CANCELLATION, sent(TOKEN to request))
                parameterOf(address = cancelled.text(LOCATION), name = ERROR) shouldBe "access_denied"
                bench.browser().post(CANCELLATION, sent(TOKEN to request)).status shouldBe MISSING
                bench.browser().post(DESCRIPTION, sent(TOKEN to request)).status shouldBe MISSING
                bench.browser().post(DESCRIPTION, sent(TOKEN to "no-token")).status shouldBe MISSING
            }
        }

        test("signs in again when the app wants a fresh login") {
            WebBench.serve { bench ->
                bench.accounts.account()
                val app = bench.register(shop())
                val browser = bench.signedIn()
                bench.accounts.clock.advance(2.minutes)
                listOf(PROMPT to "login", "max_age" to "60").forEach { demand ->
                    val request = app.authorize(demand).request()
                    browser.decide(request).text(STEP) shouldBe LOGIN
                    val again = bench.signedIn().decide(request)
                    again.text(STEP) shouldBe REDIRECT
                }
            }
        }

        test("needs a second factor when the app or its request demands one") {
            WebBench.serve { bench ->
                bench.accounts.account()
                val browser = bench.signedIn()
                val strict = bench.register(shop(isSecondFactorRequired = true))
                val demanding = strict.authorize().request()
                browser.decide(demanding).text(STEP) shouldBe "factor"
                val app = bench.register(shop())
                val multiple = app.authorize("acr_values" to Assurance.Multiple.reference)
                browser.decide(multiple.request()).text(STEP) shouldBe "factor"
            }
        }
    }

    context("an app that must not show a page") {
        test("learns whether its user is signed in") {
            WebBench.serve { bench ->
                bench.accounts.account()
                val app = bench.register(shop())
                val silent = PROMPT to "none"
                app.authorize(silent).parameter(ERROR) shouldBe LOGIN_REQUIRED
                val browser = bench.signedIn()
                val known = app.authorize(silent, cookies = browser.cookies)
                known.parameter(CODE).shouldNotBeNull()
                val stranger = bench.register(shop(isTrusted = false))
                stranger.authorize(silent, cookies = browser.cookies).parameter(ERROR) shouldBe "consent_required"
            }
        }
    }

    context("a request for a login") {
        test("never sends anybody to an address the app does not have") {
            WebBench.serve { bench ->
                val app = bench.register(shop())
                listOf(
                    App.REDIRECT to "https://evil.example/callback",
                    App.REDIRECT to "$CALLBACK/../evil",
                    App.REDIRECT to "$CALLBACK?next=evil",
                    App.REDIRECT to "http://127.0.0.1.evil.example/callback",
                    App.REDIRECT to null,
                    App.CLIENT to "nobody",
                    App.CLIENT to null,
                ).forEach { change ->
                    val refused = app.authorize(change)
                    refused.status shouldBe INVALID
                    refused.text(ERROR) shouldBe INVALID_REQUEST
                    refused.headers.contains("Location") shouldBe false
                }
                val local = app.authorize(App.REDIRECT to "http://127.0.0.1:49152/callback")
                local.status shouldBe SEE_OTHER
            }
        }

        test("tells the app what is wrong with the rest") {
            WebBench.serve { bench ->
                val app = bench.register(shop())
                mapOf(
                    "response_type" to "token" to "unsupported_response_type",
                    "code_challenge" to null to INVALID_REQUEST,
                    "code_challenge_method" to "plain" to INVALID_REQUEST,
                    App.SCOPE to ADMIN to INVALID_SCOPE,
                    AUDIENCE to "ledger" to INVALID_TARGET,
                    PROMPT to "none login" to INVALID_REQUEST,
                    "max_age" to "soon" to INVALID_REQUEST,
                    "request" to "e30.e30." to "request_not_supported",
                    "response_mode" to "fragment" to INVALID_REQUEST,
                ).forEach { (change, error) ->
                    val refused = app.authorize(change)
                    refused.location shouldStartWith CALLBACK
                    refused.parameter(ERROR) shouldBe error
                    refused.parameter(STATE) shouldBe App.STATE
                }
            }
        }

        test("can be sent ahead, so that no browser changes it, and works once") {
            WebBench.serve { bench ->
                bench.accounts.account()
                val app = bench.register(shop(isPushRequired = true))
                app.authorize().parameter(ERROR) shouldBe INVALID_REQUEST
                val pushed = app.push()
                pushed.status shouldBe CREATED
                val address = pushed.text(PUSHED)
                val begun = app.authorize(PUSHED to address, App.SCOPE to ADMIN)
                val decided = bench.signedIn().decide(begun.request())
                decided.text(STEP) shouldBe REDIRECT
                app.authorize(PUSHED to address).status shouldBe INVALID
                app.push(App.CLIENT to "nobody").status shouldBe REFUSED
                app.push(App.SCOPE to ADMIN).text(ERROR) shouldBe INVALID_SCOPE
            }
        }

        test("ends after half an hour") {
            WebBench.serve { bench ->
                bench.accounts.account()
                val app = bench.register(shop())
                val request = app.authorize().request()
                bench.accounts.clock.advance(31.minutes)
                val late = bench.signedIn().decide(request)
                late.status shouldBe MISSING
            }
        }
    }
})
