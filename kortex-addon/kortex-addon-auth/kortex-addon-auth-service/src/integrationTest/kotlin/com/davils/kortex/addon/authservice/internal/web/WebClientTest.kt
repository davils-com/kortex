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

import com.davils.kapi.runtime.client.oauth.AuthorizationResponse
import com.davils.kapi.runtime.client.oauth.ClientAuthentication.PrivateKeyJwt
import com.davils.kapi.runtime.client.oauth.Discovery
import com.davils.kapi.runtime.client.oauth.Grant
import com.davils.kapi.runtime.client.oauth.OAuthSettingsBuilder
import com.davils.kapi.runtime.client.oauth.OAuthTokens
import com.davils.kapi.runtime.client.oauth.Revocation
import com.davils.kapi.runtime.client.oauth.oauthTokens
import com.davils.kortex.addon.authservice.ClientAuthentication
import com.davils.kortex.addon.authservice.fixture.App
import com.davils.kortex.addon.authservice.fixture.CALLBACK
import com.davils.kortex.addon.authservice.fixture.LOCATION
import com.davils.kortex.addon.authservice.fixture.OK
import com.davils.kortex.addon.authservice.fixture.ORDERS
import com.davils.kortex.addon.authservice.fixture.WebBench
import com.davils.kortex.addon.authservice.fixture.agent
import com.davils.kortex.addon.authservice.fixture.claimsOf
import com.davils.kortex.addon.authservice.fixture.decide
import com.davils.kortex.addon.authservice.fixture.request
import com.davils.kortex.addon.authservice.fixture.shop
import com.davils.kortex.addon.authservice.fixture.signedIn
import com.davils.kortex.addon.authservice.fixture.told
import com.davils.krypt.core.algorithm.KeyType
import com.davils.krypt.jose.JoseKey
import com.davils.krypt.jose.jwk.JsonWebKeys
import com.davils.krypt.jose.jwk.JwkSet
import com.davils.krypt.jose.jws.JwsAlgorithm
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.ktor.http.Url

private fun appOf(app: App, bench: WebBench, configure: OAuthSettingsBuilder.() -> Unit): OAuthTokens =
    oauthTokens(bench.outside) {
        issuer = app.issuer
        clientId = app.client.id
        crypto = bench.accounts.tools.crypto
        configure()
    }

class WebClientTest : FunSpec({
    context("the client of kapi, which knows the standards and not this server") {
        test("signs a user in, renews the tokens and gives them back") {
            WebBench.serve { bench ->
                bench.accounts.account()
                val app = bench.register(shop())
                val browser = bench.signedIn()
                listOf(Discovery.OAuth, Discovery.OpenIdConnect).forEach { kind ->
                    val tokens = appOf(app, bench) {
                        discovery = kind
                        scopes = setOf("openid", "email")
                        grant = Grant.AuthorizationCode(CALLBACK) { request ->
                            val url = Url(request.url)
                            val begun = app.get("${url.encodedPath}?${url.encodedQuery}")
                            val decided = browser.decide(begun.request())
                            AuthorizationResponse.fromRedirect(decided.text(LOCATION))
                        }
                    }
                    val first = tokens.token().shouldNotBeNull()
                    app.userInfo(first.reveal()).status shouldBe OK
                    tokens.refresh(first) shouldBe true
                    val second = tokens.token().shouldNotBeNull()
                    second shouldNotBe first
                    app.userInfo(second.reveal()).status shouldBe OK
                    tokens.revoke() shouldBe Revocation.Revoked
                }
            }
        }

        test("proves an agent with a signed statement") {
            WebBench.serve { bench ->
                val crypto = bench.accounts.tools.crypto
                val pair = crypto.keys.generate(KeyType.P384)
                val keys = JwkSet(listOf(JsonWebKeys(crypto).of(pair.publicKey))).encode()
                val app = bench.register(agent(authentication = ClientAuthentication.Key, keys = keys))
                val tokens = appOf(app, bench) {
                    authentication = PrivateKeyJwt(JoseKey.Private(pair.privateKey), JwsAlgorithm.ES384)
                }
                val token = tokens.token().shouldNotBeNull()
                claimsOf(token.reveal()).told("sub") shouldBe ORDERS
            }
        }
    }
})
