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

import com.davils.kortex.addon.authservice.fixture.ACCESS
import com.davils.kortex.addon.authservice.fixture.App
import com.davils.kortex.addon.authservice.fixture.DONE
import com.davils.kortex.addon.authservice.fixture.ERROR
import com.davils.kortex.addon.authservice.fixture.INVALID_GRANT
import com.davils.kortex.addon.authservice.fixture.OK
import com.davils.kortex.addon.authservice.fixture.ORDERS
import com.davils.kortex.addon.authservice.fixture.PAYMENT
import com.davils.kortex.addon.authservice.fixture.UNAVAILABLE
import com.davils.kortex.addon.authservice.fixture.WebBench
import com.davils.kortex.addon.authservice.fixture.agent
import com.davils.kortex.addon.authservice.fixture.claimsOf
import com.davils.kortex.addon.authservice.fixture.codeFor
import com.davils.kortex.addon.authservice.fixture.given
import com.davils.kortex.addon.authservice.fixture.shop
import com.davils.kortex.addon.authservice.fixture.signedIn
import com.davils.kortex.addon.authservice.fixture.texts
import com.davils.kortex.addon.authservice.fixture.tokensFor
import com.davils.kortex.addon.authservice.fixture.told
import com.davils.kortex.addon.authservice.internal.configuration.path
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.http.HttpHeaders

private const val RESOURCE: String = "resource"
private const val DATA: String = "me/data"

class WebAccountTest : FunSpec({
    context("the data of a user") {
        test("is told whole or not at all") {
            listOf("grants", "audit").forEach { table ->
                WebBench.serve { bench ->
                    bench.accounts.account()
                    val user = bench.signedIn()
                    user.get(DATA).status shouldBe OK
                    bench.revoke(table)
                    withClue(table) { user.get(DATA).status shouldBe UNAVAILABLE }
                }
            }
        }
    }

    context("a code") {
        test("is worth nothing once the user signed out, whether it was used or not") {
            WebBench.serve { bench ->
                bench.accounts.account()
                val app = bench.register(shop())
                val user = bench.signedIn()
                val fresh = app.codeFor(user)
                val used = app.codeFor(user)
                app.exchange(used).status shouldBe OK
                user.delete("me/session").status shouldBe DONE
                listOf(fresh, used).forEach { code -> app.exchange(code).text(ERROR) shouldBe INVALID_GRANT }
            }
        }
    }

    context("the resource an app names") {
        test("becomes the audience of its tokens") {
            WebBench.serve { bench ->
                bench.accounts.account()
                val app = bench.register(shop())
                val tokens = app.tokensFor(bench.signedIn(), RESOURCE to ORDERS)
                claimsOf(tokens.text(ACCESS)).texts("aud") shouldContain ORDERS
                val orders = bench.register(agent())
                val given = orders.token(
                    App.GRANT to "client_credentials",
                    RESOURCE to PAYMENT,
                    basic = bench.basic(agent()),
                )
                claimsOf(given.text(ACCESS)).told("aud") shouldBe PAYMENT
            }
        }
    }

    context("a browser that does not tell its name") {
        test("is a device without one") {
            WebBench.serve { bench ->
                val app = bench.register(shop())
                val path = "/auth/t-${bench.accounts.tenantId}/registration"
                val answer = app.get(path) { header(key = HttpHeaders.UserAgent, value = " ") }
                answer.status shouldBe OK
            }
        }
    }
})
