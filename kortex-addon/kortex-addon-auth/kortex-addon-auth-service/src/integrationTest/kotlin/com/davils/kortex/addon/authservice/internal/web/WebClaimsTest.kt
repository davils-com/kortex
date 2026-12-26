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

import com.davils.kortex.addon.authservice.fixture.App
import com.davils.kortex.addon.authservice.fixture.FORBIDDEN
import com.davils.kortex.addon.authservice.fixture.GOODBYE
import com.davils.kortex.addon.authservice.fixture.IDENTITY
import com.davils.kortex.addon.authservice.fixture.INVALID
import com.davils.kortex.addon.authservice.fixture.LoginBench
import com.davils.kortex.addon.authservice.fixture.ME
import com.davils.kortex.addon.authservice.fixture.OK
import com.davils.kortex.addon.authservice.fixture.ORDERS
import com.davils.kortex.addon.authservice.fixture.REFUSED
import com.davils.kortex.addon.authservice.fixture.SHOP
import com.davils.kortex.addon.authservice.fixture.SoftKey
import com.davils.kortex.addon.authservice.fixture.WebBench
import com.davils.kortex.addon.authservice.fixture.claimsOf
import com.davils.kortex.addon.authservice.fixture.shop
import com.davils.kortex.addon.authservice.fixture.signedIn
import com.davils.kortex.addon.authservice.fixture.tokensFor
import com.davils.kortex.addon.authservice.fixture.told
import com.davils.kortex.addon.authservice.internal.account.Accounts
import com.davils.kortex.addon.authservice.internal.account.Identifier
import com.davils.kortex.addon.authservice.internal.account.IdentifierKind
import com.davils.krypt.jose.JsonValue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.http.HttpHeaders
import kotlin.time.Duration.Companion.minutes
import kotlin.uuid.Uuid

private const val HINT: String = "id_token_hint"
private const val RETURN: String = "post_logout_redirect_uri"
private const val IDENTITY_TYPE: String = "JWT"
private const val ACCESS_TYPE: String = "at+jwt"
private const val PARTY: String = "azp"
private const val SESSION_ID: String = "sid"
private const val LEVEL: String = "acr"
private const val ISSUER: String = "iss"
private const val SUBJECT: String = "sub"
private const val ADMIN: String = "openid auth.admin"

private suspend fun WebBench.access(app: App, subject: String, vararg facts: Pair<String, String>): String =
    sign(ACCESS_TYPE) {
        issuer = app.issuer
        tokenSubject = subject
        audience = listOf(app.issuer)
        expiresAt = accounts.clock.now() + 1.minutes
        claim(App.CLIENT, JsonValue.Text(SHOP))
        facts.forEach { (name, value) -> claim(name, JsonValue.Text(value)) }
    }

private suspend fun WebBench.hint(facts: Map<String, String?>): String = sign(IDENTITY_TYPE) {
    issuer = facts[ISSUER]
    tokenSubject = facts[SUBJECT]
    val private = facts.filterKeys { name -> name == SESSION_ID || name == PARTY }
    private.forEach { (name, value) -> if (value != null) claim(name, JsonValue.Text(value)) }
}

class WebClaimsTest : FunSpec({
    context("an access token") {
        test("describes nobody when it is about no user or says nothing of a login") {
            WebBench.serve { bench ->
                val account = "${bench.accounts.account()}"
                val app = bench.register(shop())
                val scope = App.SCOPE to "openid"
                app.userInfo(bench.access(app, account, scope, LEVEL to "")).status shouldBe OK
                listOf(
                    bench.access(app, ORDERS, scope, LEVEL to ""),
                    bench.access(app, account, scope),
                    bench.access(app, account, LEVEL to ""),
                ).forEach { token -> app.userInfo(token).status shouldBe FORBIDDEN }
                val gone = bench.access(app, account, scope, LEVEL to "", SESSION_ID to "${Uuid.random()}")
                app.userInfo(gone).status shouldBe REFUSED
            }
        }

        test("counts as the weakest login when it does not say how strong the login was") {
            WebBench.serve { bench ->
                val _ = bench.administrator()
                val app = bench.register(shop())
                val account = bench.accounts.within {
                    val name = checkNotNull(Identifier.of(IdentifierKind.Username, LoginBench.NAME))
                    checkNotNull(Accounts(this, bench.accounts.tenantId).find(name)).id
                }
                val token = bench.access(app, "$account", App.SCOPE to ADMIN, LEVEL to "unheard")
                val answer = app.get("/auth/t-${bench.accounts.tenantId}/admin/users") {
                    header(key = HttpHeaders.Authorization, value = "Bearer $token")
                }
                answer.code shouldBe "weakLogin"
            }
        }
    }

    context("a logout an app starts") {
        test("goes to the frontend when nothing says whose session it is") {
            WebBench.serve { bench ->
                bench.accounts.account()
                val app = bench.register(shop())
                val browser = bench.signedIn()
                val tokens = app.tokensFor(browser)
                val claims = claimsOf(tokens.text(IDENTITY))
                val told = listOf(SUBJECT, SESSION_ID, PARTY, ISSUER).associateWith { name -> claims.told(name) }
                app.logout().location shouldBe SoftKey.ORIGIN
                app.logout(RETURN to GOODBYE).status shouldBe INVALID
                app.logout(App.CLIENT to "nobody", RETURN to GOODBYE).status shouldBe INVALID
                val broken = told.keys.flatMap { name -> listOf(told + (name to null), told + (name to "x")) }
                val foreign = broken.filterNot { facts -> facts[PARTY] == "x" }
                foreign.forEach { facts ->
                    app.logout(HINT to bench.hint(facts), App.CLIENT to SHOP).location shouldBe SoftKey.ORIGIN
                }
                app.logout(HINT to bench.hint(told + (PARTY to "x"))).status shouldBe INVALID
                browser.get(ME).status shouldBe OK
                val hint = bench.hint(told)
                repeat(2) { app.logout(HINT to hint, RETURN to GOODBYE).location shouldBe "$GOODBYE?" }
                browser.get(ME).status shouldBe REFUSED
            }
        }
    }
})
