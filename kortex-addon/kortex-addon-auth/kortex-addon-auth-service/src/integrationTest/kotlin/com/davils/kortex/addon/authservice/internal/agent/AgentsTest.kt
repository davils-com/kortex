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

package com.davils.kortex.addon.authservice.internal.agent

import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.addon.authservice.fixture.ACCESS
import com.davils.kortex.addon.authservice.fixture.App
import com.davils.kortex.addon.authservice.fixture.AuthService
import com.davils.kortex.addon.authservice.fixture.CANCEL
import com.davils.kortex.addon.authservice.fixture.CODE
import com.davils.kortex.addon.authservice.fixture.CREATED
import com.davils.kortex.addon.authservice.fixture.DONE
import com.davils.kortex.addon.authservice.fixture.FORBIDDEN
import com.davils.kortex.addon.authservice.fixture.ID
import com.davils.kortex.addon.authservice.fixture.ME
import com.davils.kortex.addon.authservice.fixture.NEW_ADDRESS
import com.davils.kortex.addon.authservice.fixture.NOTHING
import com.davils.kortex.addon.authservice.fixture.OK
import com.davils.kortex.addon.authservice.fixture.ORDER
import com.davils.kortex.addon.authservice.fixture.ORDERS
import com.davils.kortex.addon.authservice.fixture.PASSED
import com.davils.kortex.addon.authservice.fixture.PAYMENT
import com.davils.kortex.addon.authservice.fixture.REFUSED
import com.davils.kortex.addon.authservice.fixture.SESSION
import com.davils.kortex.addon.authservice.fixture.SHOP
import com.davils.kortex.addon.authservice.fixture.Site
import com.davils.kortex.addon.authservice.fixture.WHO
import com.davils.kortex.addon.authservice.fixture.proven
import com.davils.kortex.addon.authservice.fixture.sent
import com.davils.kortex.addon.authservice.fixture.signedUp
import com.davils.kortex.addon.authservice.fixture.tokensFor
import io.kotest.assertions.nondeterministic.eventually
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlin.time.Duration.Companion.seconds

private const val AUDIENCE: String = "audience"
private const val SUBJECT: String = "subject"

private fun json(text: String): JsonObject = Json.parseToJsonElement(text).jsonObject

class AgentsTest : FunSpec({
    context("an agent with the guard") {
        test("knows the user of a browser by the token of the app, without a call to the auth service") {
            Site.open { site ->
                val told = site.orders.get(path = WHO, token = site.token())
                told.text("tenant") shouldBe AuthService.TENANT
                told.text("client") shouldBe SHOP
                told.text("isUser") shouldBe "true"
                told.text("assurance") shouldBe "Single"
                told.text("agents") shouldBe ""
                told.text("peer") shouldBe NOTHING
                site.orders.get(WHO, token = null).status shouldBe REFUSED
                site.orders.get(path = WHO, token = "no token").status shouldBe REFUSED
                val foreign = site.app.tokensFor(site.browser, AUDIENCE to PAYMENT)
                site.orders.get(path = WHO, token = foreign.text(ACCESS)).status shouldBe REFUSED
            }
        }

        test("lets an app do only what its scopes cover") {
            Site.open { site ->
                site.orders.get(path = ORDER, token = site.token()).status shouldBe FORBIDDEN
                val token = site.token(App.SCOPE to "openid orders.read")
                site.orders.get(path = ORDER, token = token).status shouldBe OK
            }
        }

        test("calls another agent for the user, which learns both") {
            Site.open { site ->
                val token = site.token()
                val told = site.orders.get(path = PASSED, token = token)
                told.status shouldBe OK
                told.text(SUBJECT) shouldBe site.orders.get(path = WHO, token = token).text(SUBJECT)
                told.text("client") shouldBe SHOP
                told.text("isUser") shouldBe "true"
                told.text("agents") shouldBe site.pki.idOf(ORDERS).text
                told.text("peer") shouldBe site.pki.idOf(ORDERS).text
            }
        }

        test("refuses a user within seconds after they signed out") {
            Site.open { site ->
                val token = site.token()
                site.orders.get(path = PASSED, token = token).status shouldBe OK
                site.browser.delete(SESSION).status shouldBe DONE
                eventually(5.seconds) { site.orders.get(path = WHO, token = token).status shouldBe REFUSED }
            }
        }

        test("lets a user do what their roles allow, from the next seconds on and no longer than that") {
            Site.open { site ->
                val token = site.token(App.SCOPE to "openid orders.cancel")
                site.orders.get(path = CANCEL, token = token).status shouldBe FORBIDDEN
                val rule = """{"roles":[{"name":"clerk","title":"Clerk","allow":[{"permission":"orders.cancel"}]}]}"""
                site.database.execute(
                    "insert into kortex_auth.policies (tenant, version, document, author, reason, created_at) " +
                        "select id, 1, '$rule', 'test', 'test', now() from kortex_auth.tenants",
                )
                site.database.execute(
                    "insert into kortex_auth.assignments (tenant, id, subject_kind, subject, kind, state, role, " +
                        "reason, author, created_at, updated_at) select tenant, gen_random_uuid(), 'user', id, " +
                        "'standing', 'active', 'clerk', 'test', 'test', now(), now() from kortex_auth.accounts",
                )
                eventually(5.seconds) { site.orders.get(path = CANCEL, token = token).status shouldBe OK }
                val narrow = site.token()
                site.orders.get(path = CANCEL, token = narrow).status shouldBe FORBIDDEN
                site.database.execute("update kortex_auth.assignments set state = 'ended'")
                eventually(5.seconds) { site.orders.get(path = CANCEL, token = token).status shouldBe FORBIDDEN }
            }
        }

        test("follows an owner who gives a role in the browser and blocks the user later") {
            Site.open { site ->
                val ada = site.auth.signedUp(site.post, NEW_ADDRESS)
                val scope = App.SCOPE to "openid orders.cancel"
                val token = site.app.tokensFor(ada, AUDIENCE to ORDERS, scope).text(ACCESS)
                site.orders.get(path = CANCEL, token = token).status shouldBe FORBIDDEN
                val owner = site.auth.proven(site.browser)
                owner.post("admin/ownership", sent(CODE to AuthService.OWNER_CODE)).status shouldBe DONE
                val role = """{"name":"clerk","title":"Clerk","allow":[{"permission":"orders.cancel"}]}"""
                val policy = """{"base":0,"reason":"Orders","roles":[$role]}"""
                owner.put("admin/policy", json(policy)).status shouldBe OK
                val user = ada.get(ME).text(ID)
                val subject = """"subject":{"kind":"user","id":"$user"}"""
                val assignment = """{$subject,"grant":{"role":"clerk"},"reason":"Orders"}"""
                owner.post("admin/assignments", json(assignment)).status shouldBe CREATED
                eventually(5.seconds) { site.orders.get(path = CANCEL, token = token).status shouldBe OK }
                owner.put("admin/users/$user/state", sent("state" to "disabled")).status shouldBe DONE
                eventually(5.seconds) { site.orders.get(path = WHO, token = token).status shouldBe REFUSED }
            }
        }

        test("refuses every user of a tenant that was closed, until it is open again") {
            Site.open { site ->
                val session = site.auth.session
                val token = site.token()
                session.suspendTenant(AuthService.TENANT).getOrNull() shouldBe Unit
                site.browser.get(ME).status shouldBe REFUSED
                eventually(5.seconds) { site.orders.get(path = WHO, token = token).status shouldBe REFUSED }
                session.resumeTenant(AuthService.TENANT).getOrNull() shouldBe Unit
                site.browser.get(ME).status shouldBe OK
                site.orders.get(path = WHO, token = token).status shouldBe REFUSED
                eventually(30.seconds) { site.orders.get(path = WHO, token = site.token()).status shouldBe OK }
            }
        }

        test("refuses a token another instance still gave right after the tenant was closed") {
            Site.open { site ->
                val session = site.auth.session
                session.resumeTenant(AuthService.TENANT).getOrNull() shouldBe Unit
                site.token().isEmpty() shouldBe false
                site.database.execute("update kortex_auth.tenants set state = 'suspended'")
                val late = site.token()
                eventually(5.seconds) { site.orders.get(path = WHO, token = late).status shouldBe REFUSED }
            }
        }

        test("refuses a user whose account was closed") {
            Site.open { site ->
                val token = site.token()
                site.database.execute("update kortex_auth.accounts set state = 'disabled', updated_at = now()")
                eventually(5.seconds) { site.orders.get(path = WHO, token = token).status shouldBe REFUSED }
            }
        }
    }
})
