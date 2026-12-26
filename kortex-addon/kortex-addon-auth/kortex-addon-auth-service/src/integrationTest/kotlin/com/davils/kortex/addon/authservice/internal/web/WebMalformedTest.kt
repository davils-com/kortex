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

import com.davils.kortex.addon.authservice.fixture.ATTEMPT
import com.davils.kortex.addon.authservice.fixture.App
import com.davils.kortex.addon.authservice.fixture.ERROR
import com.davils.kortex.addon.authservice.fixture.FACTOR
import com.davils.kortex.addon.authservice.fixture.INVALID
import com.davils.kortex.addon.authservice.fixture.INVALID_GRANT
import com.davils.kortex.addon.authservice.fixture.INVALID_REQUEST
import com.davils.kortex.addon.authservice.fixture.INVALID_SCOPE
import com.davils.kortex.addon.authservice.fixture.MISSING
import com.davils.kortex.addon.authservice.fixture.PROVING
import com.davils.kortex.addon.authservice.fixture.SHOP
import com.davils.kortex.addon.authservice.fixture.UNKNOWN_TICKET
import com.davils.kortex.addon.authservice.fixture.WebBench
import com.davils.kortex.addon.authservice.fixture.agent
import com.davils.kortex.addon.authservice.fixture.sent
import com.davils.kortex.addon.authservice.fixture.shop
import com.davils.kortex.addon.authservice.fixture.signedIn
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlin.uuid.Uuid

private const val BROKEN: String = "A"
private const val KIND: String = "client_credentials"
private const val EXCHANGE: String = "urn:ietf:params:oauth:grant-type:token-exchange"
private const val ACCESS_KIND: String = "urn:ietf:params:oauth:token-type:access_token"
private const val SUBJECT_KIND: String = "subject_token_type"

private fun json(text: String): JsonObject = Json.parseToJsonElement(text).jsonObject

private const val RESPONSE: String = """{"clientDataJSON":"$BROKEN","attestationObject":"AAAA"}"""
private val made: JsonObject =
    json("""{"offer":"x","label":"Key","passkey":{"id":"AAAA","response":$RESPONSE}}""")

class WebMalformedTest : FunSpec({
    context("a request that is not whole") {
        test("is refused at the page of the user") {
            WebBench.serve { bench ->
                bench.accounts.account()
                val user = bench.signedIn()
                user.post("me/passkeys/confirmation", made).status shouldBe INVALID
                user.post(PROVING, sent(ATTEMPT to "x", "method" to "totp")).status shouldBe INVALID
                bench.browser().post(FACTOR, sent(ATTEMPT to "x", "method" to "totp")).status shouldBe INVALID
                user.delete("me/sessions/$BROKEN").status shouldBe MISSING
                user.delete("me/passkeys/$BROKEN").status shouldBe MISSING
            }
        }

        test("is refused at the token endpoint") {
            WebBench.serve { bench ->
                val app = bench.register(shop())
                app.token(App.GRANT to "authorization_code", App.CLIENT to SHOP).text(ERROR) shouldBe INVALID_GRANT
                app.token(App.GRANT to "refresh_token", App.CLIENT to SHOP).text(ERROR) shouldBe INVALID_GRANT
                val grant = Uuid.random().toHexString()
                listOf("${grant}short", grant + UNKNOWN_TICKET).forEach { token ->
                    app.refresh(token).text(ERROR) shouldBe INVALID_GRANT
                }
                val orders = bench.register(agent())
                val basic = bench.basic(agent())
                val foreign = App.SCOPE to "orders.write"
                orders.token(App.GRANT to KIND, foreign, basic = basic).text(ERROR) shouldBe INVALID_SCOPE
                val kind = SUBJECT_KIND to ACCESS_KIND
                val acting = "actor_token" to "x"
                orders.token(App.GRANT to EXCHANGE, kind, basic = basic).text(ERROR) shouldBe INVALID_REQUEST
                orders.token(App.GRANT to EXCHANGE, kind, acting, basic = basic).text(ERROR) shouldBe INVALID_REQUEST
            }
        }
    }
})
