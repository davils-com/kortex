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

import com.davils.kortex.addon.authservice.ClientAuthentication
import com.davils.kortex.addon.authservice.GrantKind
import com.davils.kortex.addon.authservice.OAuthClient
import com.davils.kortex.addon.authservice.fixture.ACCESS
import com.davils.kortex.addon.authservice.fixture.Answer
import com.davils.kortex.addon.authservice.fixture.App
import com.davils.kortex.addon.authservice.fixture.CALLBACK
import com.davils.kortex.addon.authservice.fixture.CANCELLATION
import com.davils.kortex.addon.authservice.fixture.CREATED
import com.davils.kortex.addon.authservice.fixture.ERROR
import com.davils.kortex.addon.authservice.fixture.INVALID
import com.davils.kortex.addon.authservice.fixture.INVALID_CLIENT
import com.davils.kortex.addon.authservice.fixture.INVALID_TARGET
import com.davils.kortex.addon.authservice.fixture.MISSING
import com.davils.kortex.addon.authservice.fixture.OK
import com.davils.kortex.addon.authservice.fixture.ORDERS
import com.davils.kortex.addon.authservice.fixture.REFRESH
import com.davils.kortex.addon.authservice.fixture.TOKEN
import com.davils.kortex.addon.authservice.fixture.UNKNOWN_TICKET
import com.davils.kortex.addon.authservice.fixture.WebBench
import com.davils.kortex.addon.authservice.fixture.claimsOf
import com.davils.kortex.addon.authservice.fixture.codeFor
import com.davils.kortex.addon.authservice.fixture.decide
import com.davils.kortex.addon.authservice.fixture.sent
import com.davils.kortex.addon.authservice.fixture.shop
import com.davils.kortex.addon.authservice.fixture.signedIn
import com.davils.kortex.addon.authservice.fixture.told
import com.davils.kortex.addon.authservice.internal.configuration.address
import com.davils.kortex.addon.authservice.internal.configuration.path
import com.davils.kortex.addon.authservice.internal.token.id
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlin.uuid.Uuid

private const val ACTIVE: String = "active"
private const val YES: String = "true"
private const val NO: String = "false"
private const val INTROSPECTION: String = "token/introspection"
private const val REVOCATION: String = "token/revocation"
private const val REQUEST: String = "request_uri"
private const val RESOURCE: String = "resource"
private const val PROOF_FIELD: String = "client_secret"
private const val PORTAL: String = "portal"
private const val PLAIN: String = "plain"
private const val PREFIX: String = "urn:ietf:params:oauth:request_uri:"

private fun portal(id: String = PORTAL, isRenewed: Boolean = true): OAuthClient = OAuthClient(
    id = id,
    name = "The portal",
    authentication = ClientAuthentication.Secret,
    isTrusted = true,
    allowedGrants = setOfNotNull(GrantKind.AuthorizationCode, GrantKind.RefreshToken.takeIf { isRenewed }),
    allowedRedirects = listOf(CALLBACK),
)

private suspend fun App.introspect(token: String, basic: String): Answer =
    post(path = INTROSPECTION, fields = listOf(TOKEN to token), basic = basic)

class WebProofTest : FunSpec({
    context("an app that keeps a secret") {
        test("learns whether its refresh token still counts, and nothing about the one of another app") {
            WebBench.serve { bench ->
                val account = bench.accounts.account()
                val app = bench.register(portal())
                val secret = bench.secret(app.client)
                val basic = App.basicOf(id = PORTAL, secret = secret)
                val tokens = app.exchange(app.codeFor(bench.signedIn()), PROOF_FIELD to secret)
                val token = tokens.text(REFRESH)
                val known = app.introspect(token, basic)
                known.text(ACTIVE) shouldBe YES
                known.text("sub") shouldBe "$account"
                known.body.containsKey("aud") shouldBe false
                val other = bench.register(portal(id = PLAIN))
                other.introspect(token, bench.basic(other.client)).text(ACTIVE) shouldBe NO
                app.refresh(token, PROOF_FIELD to secret).status shouldBe OK
                app.introspect(token, basic).text(ACTIVE) shouldBe NO
            }
        }

        test("cannot make up a refresh token for a grant that has none") {
            WebBench.serve { bench ->
                bench.accounts.account()
                val app = bench.register(portal(isRenewed = false))
                val secret = bench.secret(app.client)
                val basic = App.basicOf(id = PORTAL, secret = secret)
                val tokens = app.exchange(app.codeFor(bench.signedIn()), PROOF_FIELD to secret)
                tokens.body.containsKey(REFRESH) shouldBe false
                val access = tokens.text(ACCESS)
                val told = claimsOf(access).told("grant_id")
                val grant = told.replace(oldValue = "-", newValue = "")
                val unknown = Uuid.random().toHexString() + UNKNOWN_TICKET
                listOf("${grant}short", grant + UNKNOWN_TICKET, unknown).forEach { made ->
                    app.introspect(made, basic).text(ACTIVE) shouldBe NO
                    app.post(path = REVOCATION, fields = listOf(TOKEN to made), basic = basic).status shouldBe OK
                }
                app.introspect(access, basic).text(ACTIVE) shouldBe YES
            }
        }
    }

    context("a request that is sent ahead") {
        test("is refused without one proof of the app and for an agent it may not reach") {
            WebBench.serve { bench ->
                val app = bench.register(shop())
                val doubled = app.push(PROOF_FIELD to PLAIN, "client_assertion" to PLAIN)
                doubled.text(ERROR) shouldBe INVALID_CLIENT
                app.push(RESOURCE to "ledger").text(ERROR) shouldBe INVALID_TARGET
                app.push(RESOURCE to ORDERS).status shouldBe CREATED
            }
        }

        test("is only found at its own address and by its own app") {
            WebBench.serve { bench ->
                val app = bench.register(shop())
                val other = bench.register(portal())
                val address = app.push().text(REQUEST)
                other.authorize(REQUEST to address).status shouldBe INVALID
                listOf("${PREFIX}short", PREFIX + UNKNOWN_TICKET, address.removePrefix(PREFIX)).forEach { made ->
                    app.authorize(REQUEST to made).status shouldBe INVALID
                }
            }
        }

        test("is neither decided nor cancelled by a token that is none") {
            WebBench.serve { bench ->
                bench.accounts.account()
                val browser = bench.signedIn()
                listOf("short", UNKNOWN_TICKET).forEach { made ->
                    browser.decide(made).status shouldBe MISSING
                    browser.post(CANCELLATION, sent(TOKEN to made)).status shouldBe MISSING
                }
            }
        }
    }
})
