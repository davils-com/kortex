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

package com.davils.kortex.addon.authservice

import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.addon.authservice.fixture.ACCESS
import com.davils.kortex.addon.authservice.fixture.Answer
import com.davils.kortex.addon.authservice.fixture.App
import com.davils.kortex.addon.authservice.fixture.AuthDatabase
import com.davils.kortex.addon.authservice.fixture.AuthService
import com.davils.kortex.addon.authservice.fixture.CODE
import com.davils.kortex.addon.authservice.fixture.DONE
import com.davils.kortex.addon.authservice.fixture.FORBIDDEN
import com.davils.kortex.addon.authservice.fixture.LOCATION
import com.davils.kortex.addon.authservice.fixture.ORDERS
import com.davils.kortex.addon.authservice.fixture.Post
import com.davils.kortex.addon.authservice.fixture.STEP
import com.davils.kortex.addon.authservice.fixture.Servers
import com.davils.kortex.addon.authservice.fixture.agent
import com.davils.kortex.addon.authservice.fixture.decide
import com.davils.kortex.addon.authservice.fixture.parameterOf
import com.davils.kortex.addon.authservice.fixture.proven
import com.davils.kortex.addon.authservice.fixture.request
import com.davils.kortex.addon.authservice.fixture.shop
import com.davils.kortex.addon.authservice.fixture.signedUp
import com.davils.kortex.network.server.Exposure
import io.kotest.assertions.nondeterministic.eventually
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val ADDRESS: String = "ada@example.org"
private const val PASSWORD: String = "a phrase for the tests"
private const val PHRASE_FIELD: String = "password"
private const val OTHER: String = "other"
private const val OTHER_NAME: String = "Other"
private const val UNKNOWN: Int = 404
private const val VERIFICATION: String = "registrations/verification"
private const val REGISTRATION: String = "registration"
private const val REGISTRATIONS: String = "registrations"
private const val LOGINS: String = "logins"
private const val TENANT_NAME: String = "Acme"
private const val EMAIL: String = "email"
private const val NAME: String = "name"
private const val TOKEN: String = "token"
private const val REFUSED: Int = 401
private const val OK: Int = 200
private val patience: Duration = 15.seconds

private fun sent(vararg fields: Pair<String, String>): JsonObject {
    val values = fields.toMap()
    return JsonObject(values.mapValues { (_, value) -> JsonPrimitive(value) })
}

private fun shown(message: AuthMessage): String = checkNotNull(message.token).reveal { text -> text.concatToString() }

class AuthTest : FunSpec({
    context("a service with the addon") {
        test("registers a user from the browser to the first page, with the mail its job sends") {
            val post = Post()
            AuthService.serve(database = AuthDatabase(Servers.shared()), configure = { sender = post }) { service ->
                val browser = service.browser()
                browser.post(REGISTRATIONS, sent(EMAIL to ADDRESS, PHRASE_FIELD to PASSWORD))
                eventually(patience) { post.sent.size shouldBe 1 }
                val token = shown(post.sent.first())
                browser.post(VERIFICATION, sent(TOKEN to token, PHRASE_FIELD to PASSWORD))
                val answer: Answer = browser.post(LOGINS, sent(NAME to ADDRESS, PHRASE_FIELD to PASSWORD))
                answer.text("status") shouldBe "signedIn"
                browser.get("me").status shouldBe OK
                service.browser().get("me").status shouldBe REFUSED
            }
        }

        test("signs a user in to an application of its configuration") {
            val model = AuthModel(
                party = AuthService.party,
                knownTenants = mapOf(AuthService.TENANT to TENANT_NAME),
                knownClients = mapOf(AuthService.TENANT to listOf(shop(isTrusted = false), agent())),
            )
            val post = Post()
            val database = AuthDatabase(Servers.shared())
            AuthService.serve(model = model, database = database, configure = { sender = post }) { service ->
                val browser = service.browser()
                browser.post(REGISTRATIONS, sent(EMAIL to ADDRESS, PHRASE_FIELD to PASSWORD))
                eventually(patience) { post.sent.size shouldBe 1 }
                val token = shown(post.sent.first())
                browser.post(VERIFICATION, sent(TOKEN to token, PHRASE_FIELD to PASSWORD))
                browser.post(LOGINS, sent(NAME to ADDRESS, PHRASE_FIELD to PASSWORD)).status shouldBe OK
                val app = service.app(shop())
                val request = app.authorize("audience" to ORDERS).request()
                browser.decide(request).text(STEP) shouldBe "consent"
                val decided = browser.decide(request, isAllowed = true)
                val code = checkNotNull(parameterOf(address = decided.text(LOCATION), name = "code"))
                val tokens = app.exchange(code)
                app.userInfo(tokens.text(ACCESS)).status shouldBe OK
                val secret = service.session.issueClientSecret(tenant = AuthService.TENANT, client = ORDERS).getOrNull()
                val shownSecret = checkNotNull(secret).reveal { text -> text.concatToString() }
                val basic = App.basicOf(id = ORDERS, secret = shownSecret)
                val asked = listOf(TOKEN to tokens.text(ACCESS))
                val known = service.app(agent()).post(path = "token/introspection", fields = asked, basic = basic)
                known.text("active") shouldBe "true"
            }
        }

        test("hands out a code for the owner of a tenant, which works once") {
            val model = AuthModel(
                party = AuthService.party,
                knownTenants = mapOf(AuthService.TENANT to TENANT_NAME),
                administration = AuthAdministrationModel(allowedExposures = setOf(Exposure.Public)),
            )
            val post = Post()
            val database = AuthDatabase(Servers.shared())
            AuthService.serve(model = model, database = database, configure = { sender = post }) { service ->
                val session = service.session
                session.issueOwnerCode(OTHER).failureOrNull() shouldBe ClientFailure.UnknownTenant
                val code = checkNotNull(session.issueOwnerCode(AuthService.TENANT).getOrNull())
                val claim = sent(CODE to code.reveal { text -> text.concatToString() })
                val owner = service.proven(service.signedUp(post))
                owner.post("admin/ownership", claim).status shouldBe DONE
                owner.post("admin/ownership", claim).status shouldBe FORBIDDEN
            }
        }

        test("creates tenants while it runs, each name once") {
            val database = AuthDatabase(Servers.shared())
            AuthService.serve(database = database, configure = { sender = Post() }) { service ->
                service.session.createTenant(slug = OTHER, name = OTHER_NAME) shouldBe TenantCreation.Created
                service.session.createTenant(slug = OTHER, name = "Again") shouldBe TenantCreation.Taken
                service.session.createTenant(slug = OTHER_NAME, name = OTHER_NAME) shouldBe TenantCreation.Malformed
                val again = service.session.createTenant(slug = AuthService.TENANT, name = TENANT_NAME)
                again shouldBe TenantCreation.Taken
                service.browser(OTHER).get(REGISTRATION).status shouldBe OK
            }
        }

        test("starts with a tenant that is closed, which stays so") {
            val model = AuthModel(
                party = AuthService.party,
                knownTenants = mapOf(AuthService.TENANT to TENANT_NAME),
                knownClients = mapOf(AuthService.TENANT to listOf(shop())),
            )
            val database = AuthDatabase(Servers.shared())
            AuthService.serve(model = model, database = database, configure = { sender = Post() }) { service ->
                service.session.suspendTenant(OTHER).failureOrNull() shouldBe ClientFailure.UnknownTenant
                service.session.suspendTenant(AuthService.TENANT).getOrNull() shouldBe Unit
                service.browser().get(REGISTRATION).status shouldBe UNKNOWN
            }
            AuthService.serve(model = model, database = database, configure = { sender = Post() }) { service ->
                service.browser().get(REGISTRATION).status shouldBe UNKNOWN
                service.session.resumeTenant(AuthService.TENANT).getOrNull() shouldBe Unit
                service.browser().get(REGISTRATION).status shouldBe OK
            }
        }
    }
})
