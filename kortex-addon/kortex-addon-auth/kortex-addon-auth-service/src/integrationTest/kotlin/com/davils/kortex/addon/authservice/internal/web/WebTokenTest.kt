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

import com.davils.kortex.addon.authservice.OAuthClient
import com.davils.kortex.addon.authservice.RegistrationField
import com.davils.kortex.addon.authservice.fixture.ACCESS
import com.davils.kortex.addon.authservice.fixture.ADDRESS
import com.davils.kortex.addon.authservice.fixture.Answer
import com.davils.kortex.addon.authservice.fixture.App
import com.davils.kortex.addon.authservice.fixture.CALLBACK
import com.davils.kortex.addon.authservice.fixture.DONE
import com.davils.kortex.addon.authservice.fixture.EMAIL
import com.davils.kortex.addon.authservice.fixture.ERROR
import com.davils.kortex.addon.authservice.fixture.GOODBYE
import com.davils.kortex.addon.authservice.fixture.IDENTITY
import com.davils.kortex.addon.authservice.fixture.INVALID
import com.davils.kortex.addon.authservice.fixture.INVALID_CLIENT
import com.davils.kortex.addon.authservice.fixture.INVALID_GRANT
import com.davils.kortex.addon.authservice.fixture.INVALID_REQUEST
import com.davils.kortex.addon.authservice.fixture.INVALID_SCOPE
import com.davils.kortex.addon.authservice.fixture.INVALID_TARGET
import com.davils.kortex.addon.authservice.fixture.LoginBench
import com.davils.kortex.addon.authservice.fixture.ME
import com.davils.kortex.addon.authservice.fixture.MISSING
import com.davils.kortex.addon.authservice.fixture.OFFLINE
import com.davils.kortex.addon.authservice.fixture.OK
import com.davils.kortex.addon.authservice.fixture.ORDERS
import com.davils.kortex.addon.authservice.fixture.PAYMENT
import com.davils.kortex.addon.authservice.fixture.REFRESH
import com.davils.kortex.addon.authservice.fixture.REFUSED
import com.davils.kortex.addon.authservice.fixture.SESSION
import com.davils.kortex.addon.authservice.fixture.SHOP
import com.davils.kortex.addon.authservice.fixture.SoftKey
import com.davils.kortex.addon.authservice.fixture.TOKEN
import com.davils.kortex.addon.authservice.fixture.UNAVAILABLE
import com.davils.kortex.addon.authservice.fixture.UNKNOWN_TICKET
import com.davils.kortex.addon.authservice.fixture.WebBench
import com.davils.kortex.addon.authservice.fixture.agent
import com.davils.kortex.addon.authservice.fixture.claimsOf
import com.davils.kortex.addon.authservice.fixture.codeFor
import com.davils.kortex.addon.authservice.fixture.headerOf
import com.davils.kortex.addon.authservice.fixture.shop
import com.davils.kortex.addon.authservice.fixture.signedIn
import com.davils.kortex.addon.authservice.fixture.tokensFor
import com.davils.kortex.addon.authservice.fixture.told
import com.davils.kortex.addon.authservice.internal.registration.RegistrationRules
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldStartWith
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.jsonObject
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds

private const val ACTIVE: String = "active"
private const val HINT: String = "id_token_hint"
private const val RETURN: String = "post_logout_redirect_uri"
private const val AUDIENCE: String = "audience"
private const val INTROSPECTION: String = "token/introspection"
private const val REVOCATION: String = "token/revocation"
private const val NOT_SIGNED: String = "no-token"
private const val READ: String = "orders.read"
private const val NO: String = "false"
private const val PASSES: Int = 5
private const val EXCHANGED_FIELD: String = "subject_token"
private const val ACCESS_TYPE: String = "urn:ietf:params:oauth:token-type:access_token"

private val plan: RegistrationField = RegistrationField(name = "plan", isClaim = true)
private val asking: RegistrationRules = RegistrationRules(fields = listOf(plan, RegistrationField(name = "note")))
private val other: OAuthClient = OAuthClient(id = "other", name = "Other", allowedRedirects = listOf(CALLBACK))

private suspend fun App.swap(token: String, basic: String, vararg changed: Pair<String, String?>): Answer {
    val fields = mapOf(
        App.GRANT to "urn:ietf:params:oauth:grant-type:token-exchange",
        EXCHANGED_FIELD to token,
        "subject_token_type" to ACCESS_TYPE,
        AUDIENCE to PAYMENT,
    )
    return post(path = "token", fields = (fields + changed).toList(), basic = basic)
}

private suspend fun App.introspect(token: String, basic: String?): Answer =
    post(path = INTROSPECTION, fields = listOf(TOKEN to token), basic = basic)

class WebTokenTest : FunSpec({
    context("a code") {
        test("works once, and a second use ends the session it came from") {
            WebBench.serve { bench ->
                bench.accounts.account()
                val app = bench.register(shop())
                val browser = bench.signedIn()
                val code = app.codeFor(browser)
                val tokens = app.exchange(code)
                tokens.status shouldBe OK
                app.exchange(code).text(ERROR) shouldBe INVALID_GRANT
                app.refresh(tokens.text(REFRESH)).text(ERROR) shouldBe INVALID_GRANT
                browser.get(ME).status shouldBe REFUSED
                app.userInfo(tokens.text(ACCESS)).status shouldBe REFUSED
            }
        }

        test("is worth nothing without what the app began with") {
            WebBench.serve { bench ->
                bench.accounts.account()
                val app = bench.register(shop())
                val other = bench.register(other)
                val browser = bench.signedIn()
                listOf(
                    "code_verifier" to App.VERIFIER.reversed(),
                    "code_verifier" to null,
                    App.REDIRECT to GOODBYE,
                    App.REDIRECT to null,
                    App.CLIENT to other.client.id,
                ).forEach { change ->
                    val refused = app.exchange(app.codeFor(browser), change)
                    refused.status shouldBe INVALID
                    refused.text(ERROR) shouldBe INVALID_GRANT
                }
                app.exchange("no-code").text(ERROR) shouldBe INVALID_GRANT
                val late = app.codeFor(browser)
                bench.accounts.clock.advance(61.seconds)
                app.exchange(late).text(ERROR) shouldBe INVALID_GRANT
                browser.get(ME).status shouldBe OK
            }
        }

        test("goes to one of two apps that send it at once") {
            WebBench.serve { bench ->
                bench.accounts.account()
                val app = bench.register(shop())
                val code = app.codeFor(bench.signedIn())
                val answers = coroutineScope { List(2) { async { app.exchange(code).status } }.awaitAll() }
                answers.sorted() shouldBe listOf(OK, INVALID)
            }
        }
    }

    context("a refresh token") {
        test("is replaced by every use, and an old one ends everything") {
            WebBench.serve { bench ->
                bench.accounts.account()
                val app = bench.register(shop())
                val browser = bench.signedIn()
                val first = app.tokensFor(browser, App.SCOPE to "openid email").text(REFRESH)
                bench.accounts.clock.advance(1.hours)
                val renewed = app.refresh(first, App.SCOPE to "openid")
                renewed.status shouldBe OK
                renewed.text(App.SCOPE) shouldBe "openid"
                val second = renewed.text(REFRESH)
                second shouldNotBe first
                app.refresh(second, App.SCOPE to "openid phone").text(ERROR) shouldBe INVALID_SCOPE
                val third = app.refresh(second).text(REFRESH)
                app.refresh(first).text(ERROR) shouldBe INVALID_GRANT
                app.refresh(third).text(ERROR) shouldBe INVALID_GRANT
                browser.get(ME).status shouldBe REFUSED
            }
        }

        test("ends with the session of its user, unless the user let the app go on") {
            WebBench.serve { bench ->
                bench.accounts.account()
                val app = bench.register(shop())
                val browser = bench.signedIn()
                val bound = app.tokensFor(browser).text(REFRESH)
                val offline = app.tokensFor(browser, App.SCOPE to OFFLINE).text(REFRESH)
                browser.delete(SESSION).status shouldBe DONE
                app.refresh(bound).text(ERROR) shouldBe INVALID_GRANT
                val renewed = app.refresh(offline)
                renewed.status shouldBe OK
                claimsOf(renewed.text(ACCESS)).containsKey("sid") shouldBe false
                bench.accounts.clock.advance(31.days)
                app.refresh(renewed.text(REFRESH)).text(ERROR) shouldBe INVALID_GRANT
            }
        }

        test("belongs to its app and its tenant") {
            WebBench.serve { bench ->
                bench.accounts.account()
                val app = bench.register(shop())
                val other = bench.register(other)
                val token = app.tokensFor(bench.signedIn()).text(REFRESH)
                other.refresh(token).text(ERROR) shouldBe INVALID_GRANT
                val foreign = bench.app(client = shop(), slug = bench.tenant("elsewhere"))
                foreign.refresh(token).text(ERROR) shouldBe INVALID_CLIENT
                app.refresh(NOT_SIGNED).text(ERROR) shouldBe INVALID_GRANT
                app.refresh(token).status shouldBe OK
            }
        }

        test("can be given back") {
            WebBench.serve { bench ->
                bench.accounts.account()
                val app = bench.register(shop())
                val tokens = app.tokensFor(bench.signedIn())
                val named = App.CLIENT to SHOP
                app.post(REVOCATION, listOf(TOKEN to tokens.text(REFRESH), named)).status shouldBe OK
                app.post(REVOCATION, listOf(TOKEN to "unknown", named)).status shouldBe OK
                val access = app.post(REVOCATION, listOf(TOKEN to tokens.text(ACCESS), named))
                access.text(ERROR) shouldBe "unsupported_token_type"
                app.refresh(tokens.text(REFRESH)).text(ERROR) shouldBe INVALID_GRANT
            }
        }
    }

    context("an agent") {
        test("proves itself with a secret and gets a token of its own") {
            WebBench.serve { bench ->
                val app = bench.register(agent())
                val secret = bench.secret(app.client)
                val kind = App.GRANT to "client_credentials"
                val basic = app.token(kind, basic = App.basicOf(id = ORDERS, secret = secret))
                basic.status shouldBe OK
                basic.body.containsKey(REFRESH) shouldBe false
                val claims = claimsOf(basic.text(ACCESS))
                claims.told("sub") shouldBe ORDERS
                claims.told("aud") shouldBe PAYMENT
                claims.told(App.SCOPE) shouldBe READ
                app.token(kind, App.CLIENT to ORDERS, "client_secret" to secret).status shouldBe OK
                val foreign = app.token(kind, AUDIENCE to "ledger", basic = App.basicOf(id = ORDERS, secret = secret))
                foreign.text(ERROR) shouldBe INVALID_TARGET
                app.userInfo(basic.text(ACCESS)).status shouldBe REFUSED
                listOf(
                    app.token(kind, basic = App.basicOf(id = ORDERS, secret = UNKNOWN_TICKET)),
                    app.token(kind, basic = "Basic %%%"),
                    app.token(kind, basic = "Bearer $secret"),
                    app.token(kind, App.CLIENT to PAYMENT, basic = App.basicOf(id = ORDERS, secret = secret)),
                    app.token(kind, "client_secret" to secret, basic = App.basicOf(id = ORDERS, secret = secret)),
                    app.token(kind, App.CLIENT to ORDERS),
                    app.token(kind),
                ).forEach { refused ->
                    refused.status shouldBe REFUSED
                    refused.text(ERROR) shouldBe INVALID_CLIENT
                    refused.headers["WWW-Authenticate"].orEmpty() shouldStartWith "Basic"
                }
            }
        }

        test("acts for a user at another agent with a token for that one only") {
            WebBench.serve { bench ->
                val account = bench.accounts.account()
                val app = bench.register(shop())
                val browser = bench.signedIn()
                val agent = bench.register(agent())
                val basic = bench.basic(agent.client)
                val asked = App.SCOPE to "openid orders.read"
                val token = app.tokensFor(browser, asked, AUDIENCE to ORDERS).text(ACCESS)
                val swapped = agent.swap(token, basic, App.SCOPE to READ)
                swapped.status shouldBe OK
                swapped.text("issued_token_type") shouldBe ACCESS_TYPE
                val claims = claimsOf(swapped.text(ACCESS))
                claims.told("sub") shouldBe "$account"
                claims.told("aud") shouldBe PAYMENT
                claims.getValue("act").jsonObject.told("sub") shouldBe ORDERS
                claims.told("exp") shouldBe claimsOf(token).told("exp")
                mapOf(
                    AUDIENCE to "ledger" to INVALID_TARGET,
                    AUDIENCE to null to INVALID_TARGET,
                    App.SCOPE to "openid email" to INVALID_SCOPE,
                    EXCHANGED_FIELD to swapped.text(ACCESS) to INVALID_REQUEST,
                    EXCHANGED_FIELD to "$token-" to INVALID_REQUEST,
                    "actor_token" to token to INVALID_REQUEST,
                    "requested_token_type" to "urn:ietf:params:oauth:token-type:refresh_token" to INVALID_REQUEST,
                ).forEach { (change, error) -> agent.swap(token, basic, change).text(ERROR) shouldBe error }
                browser.delete(SESSION).status shouldBe DONE
                agent.swap(token, basic).text(ERROR) shouldBe INVALID_REQUEST
            }
        }

        test("cannot pass the token of a user on without end") {
            WebBench.serve { bench ->
                bench.accounts.account()
                val app = bench.register(shop())
                val agents = listOf(agent(to = PAYMENT), agent(id = PAYMENT, to = ORDERS)).map { client ->
                    bench.register(client) to bench.basic(client)
                }
                val first = app.tokensFor(bench.signedIn(), AUDIENCE to ORDERS).text(ACCESS)
                val last = (0 until PASSES).fold(first) { token, index ->
                    val (agent, basic) = agents[index % 2]
                    val swapped = agent.swap(token, basic, AUDIENCE to agent.client.audiences.single())
                    swapped.text(ACCESS)
                }
                val (agent, basic) = agents[PASSES % 2]
                agent.swap(last, basic, AUDIENCE to ORDERS).text(ERROR) shouldBe INVALID_REQUEST
            }
        }

        test("can ask whether a token still counts, but only about its own") {
            WebBench.serve { bench ->
                bench.accounts.account()
                val app = bench.register(shop())
                val browser = bench.signedIn()
                val orders = bench.register(agent())
                val payment = bench.register(agent(id = PAYMENT))
                val basic = bench.basic(orders.client)
                val stranger = bench.basic(payment.client)
                val token = app.tokensFor(browser, AUDIENCE to ORDERS).text(ACCESS)
                val known = orders.introspect(token, basic)
                known.text(ACTIVE) shouldBe "true"
                known.text(App.CLIENT) shouldBe SHOP
                payment.introspect(token, stranger).text(ACTIVE) shouldBe NO
                orders.introspect(NOT_SIGNED, basic).text(ACTIVE) shouldBe NO
                val public = app.post(INTROSPECTION, listOf(TOKEN to token, App.CLIENT to SHOP))
                public.status shouldBe REFUSED
                browser.delete(SESSION).status shouldBe DONE
                orders.introspect(token, basic).text(ACTIVE) shouldBe NO
            }
        }
    }

    context("the token endpoint") {
        test("answers what it does not understand the way OAuth does") {
            WebBench.serve { bench ->
                val app = bench.register(shop())
                val named = App.CLIENT to SHOP
                app.token(named).text(ERROR) shouldBe INVALID_REQUEST
                app.token(named, App.GRANT to "password").text(ERROR) shouldBe "unsupported_grant_type"
                app.token(named, App.GRANT to "client_credentials").text(ERROR) shouldBe "unauthorized_client"
                val refused = app.token(named, App.GRANT to "refresh_token")
                refused.headers["Access-Control-Allow-Origin"] shouldBe "*"
                bench.app(client = shop(), slug = "nowhere").token(named, App.GRANT to "x").status shouldBe MISSING
                bench.revoke("clients")
                app.token(named, App.GRANT to "x").status shouldBe UNAVAILABLE
            }
        }
    }

    context("the description of the user") {
        test("says what the scopes of the token allow, and nothing without openid") {
            WebBench.serve(registration = asking) { bench ->
                bench.accounts.account(email = ADDRESS)
                val app = bench.register(shop())
                val browser = bench.signedIn()
                val all = app.userInfo(app.tokensFor(browser, App.SCOPE to "openid profile phone").text(ACCESS))
                all.text("preferred_username") shouldBe LoginBench.NAME
                all.body.containsKey(EMAIL) shouldBe false
                all.body.containsKey("phone_number") shouldBe false
                val alone = app.tokensFor(browser, App.SCOPE to READ)
                alone.body.containsKey(IDENTITY) shouldBe false
                app.userInfo(alone.text(ACCESS)).status shouldBe REFUSED
                app.userInfo(NOT_SIGNED).status shouldBe REFUSED
            }
        }
    }

    context("a logout an app starts") {
        test("ends the session and brings the user back to the app") {
            WebBench.serve { bench ->
                bench.accounts.account()
                val app = bench.register(shop())
                val browser = bench.signedIn()
                val hint = app.tokensFor(browser).text(IDENTITY)
                app.logout(HINT to hint, RETURN to "https://evil.example/").status shouldBe INVALID
                app.logout(HINT to hint, App.CLIENT to "nobody").status shouldBe INVALID
                browser.get(ME).status shouldBe OK
                bench.accounts.clock.advance(1.hours)
                val ended = app.logout(HINT to hint, RETURN to GOODBYE, "state" to "s")
                ended.location shouldBe "$GOODBYE?state=s"
                browser.get(ME).status shouldBe REFUSED
            }
        }

        test("without a proof whose session it is only shows the frontend") {
            WebBench.serve { bench ->
                bench.accounts.account()
                val app = bench.register(shop())
                val browser = bench.signedIn()
                val access = app.tokensFor(browser).text(ACCESS)
                listOf(null, NOT_SIGNED, access).forEach { hint ->
                    app.logout(HINT to hint, App.CLIENT to SHOP, RETURN to GOODBYE).location shouldBe SoftKey.ORIGIN
                }
                browser.get(ME).status shouldBe OK
            }
        }
    }

    context("the description of the provider") {
        test("names the endpoints and the keys a token is checked with") {
            WebBench.serve { bench ->
                bench.accounts.account()
                val app = bench.register(shop())
                val slug = app.issuer.substringAfterLast('/')
                val described = app.get("/auth/$slug/.well-known/openid-configuration")
                described.text("issuer") shouldBe app.issuer
                described.headers["Cache-Control"] shouldBe "public, max-age=300"
                app.get("/.well-known/oauth-authorization-server/auth/$slug").body shouldBe described.body
                val keys = app.get("/auth/$slug/keys").list("keys")
                val key = keys.single().jsonObject
                key.containsKey("d") shouldBe false
                val token = app.tokensFor(bench.signedIn()).text(ACCESS)
                headerOf(token).told("kid") shouldBe key.told("kid")
                app.get("/auth/nowhere/keys").status shouldBe MISSING
            }
        }
    }
})
