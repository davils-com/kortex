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
import com.davils.kortex.addon.authservice.fixture.ADDRESS
import com.davils.kortex.addon.authservice.fixture.APPLICATIONS
import com.davils.kortex.addon.authservice.fixture.ATTEMPT
import com.davils.kortex.addon.authservice.fixture.Answer
import com.davils.kortex.addon.authservice.fixture.App
import com.davils.kortex.addon.authservice.fixture.AuthService
import com.davils.kortex.addon.authservice.fixture.Browser
import com.davils.kortex.addon.authservice.fixture.CANCELLATION
import com.davils.kortex.addon.authservice.fixture.CODE
import com.davils.kortex.addon.authservice.fixture.DECISION
import com.davils.kortex.addon.authservice.fixture.DESCRIPTION
import com.davils.kortex.addon.authservice.fixture.EMAIL
import com.davils.kortex.addon.authservice.fixture.FACTOR
import com.davils.kortex.addon.authservice.fixture.LABEL
import com.davils.kortex.addon.authservice.fixture.LOGINS
import com.davils.kortex.addon.authservice.fixture.ME
import com.davils.kortex.addon.authservice.fixture.NEW_ADDRESS
import com.davils.kortex.addon.authservice.fixture.NEXT
import com.davils.kortex.addon.authservice.fixture.PASSKEYS
import com.davils.kortex.addon.authservice.fixture.PASSWORD
import com.davils.kortex.addon.authservice.fixture.PHONE
import com.davils.kortex.addon.authservice.fixture.PHRASE_FIELD
import com.davils.kortex.addon.authservice.fixture.PROOF
import com.davils.kortex.addon.authservice.fixture.PROOFS
import com.davils.kortex.addon.authservice.fixture.PROVING
import com.davils.kortex.addon.authservice.fixture.RECOVERY
import com.davils.kortex.addon.authservice.fixture.REFUSED
import com.davils.kortex.addon.authservice.fixture.REGISTRATIONS
import com.davils.kortex.addon.authservice.fixture.RESETS
import com.davils.kortex.addon.authservice.fixture.SHOP
import com.davils.kortex.addon.authservice.fixture.TOKEN
import com.davils.kortex.addon.authservice.fixture.TOTP
import com.davils.kortex.addon.authservice.fixture.UNAVAILABLE
import com.davils.kortex.addon.authservice.fixture.UNKNOWN_TICKET
import com.davils.kortex.addon.authservice.fixture.WebBench
import com.davils.kortex.addon.authservice.fixture.credentials
import com.davils.kortex.addon.authservice.fixture.request
import com.davils.kortex.addon.authservice.fixture.sent
import com.davils.kortex.addon.authservice.fixture.shop
import com.davils.kortex.addon.authservice.fixture.signedIn
import com.davils.kortex.addon.authservice.fixture.tokensFor
import com.davils.kortex.addon.authservice.internal.configuration.path
import com.davils.kortex.addon.authservice.internal.token.id
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.ktor.client.request.get
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlin.uuid.Uuid

private const val GROUPS: String = "admin/groups"
private const val POLICY: String = "admin/policy"
private const val UNITS: String = "admin/units"
private const val ASSIGNMENTS: String = "admin/assignments"
private const val SETTINGS: String = "admin/settings"
private const val USERS: String = "admin/users"
private const val NAMED: String = """{"name":"North"}"""

private fun json(text: String): JsonObject = Json.parseToJsonElement(text).jsonObject

private suspend fun Browser.answers(calls: List<Pair<String, JsonObject?>>): Map<String, Int> =
    calls.associate { (call, body) ->
        val (method, path) = call.split(' ')
        val sent = body ?: JsonObject(emptyMap())
        val answering: Map<String, suspend () -> Answer> = mapOf(
            "GET" to { get(path) },
            "DELETE" to { delete(path) },
            "PUT" to { put(path, sent) },
            "POST" to { post(path, sent) },
        )
        call to answering.getValue(method)().status
    }

private fun Map<String, Int>.shouldBeUnavailable() {
    filterValues { status -> status != UNAVAILABLE } shouldBe emptyMap()
}

class WebOutageTest : FunSpec({
    context("a database that does not answer") {
        test("is told to an administrator by every operation") {
            WebBench.serve { bench ->
                val admin = bench.administrator()
                val id = Uuid.random()
                val grant = """{"subject":{"kind":"user","id":"$id"},"grant":{"role":"reader"},"reason":"Ticket 7"}"""
                val emergency = """{"assignment":"$id","reason":"Outage","minutes":10}"""
                val calls = listOf(
                    "GET $USERS" to null,
                    "GET $USERS?name=ada" to null,
                    "GET $USERS/$id" to null,
                    "DELETE $USERS/$id" to null,
                    "DELETE $USERS/$id/sessions" to null,
                    "DELETE $USERS/$id/factors" to null,
                    "PUT $USERS/$id/state" to sent("state" to "disabled"),
                    "POST admin/invitations" to sent(EMAIL to NEW_ADDRESS),
                    "GET admin/permissions" to null,
                    "GET $POLICY" to null,
                    "PUT $POLICY" to json("""{"base":0,"reason":"Ticket 7","roles":[]}"""),
                    "GET $POLICY/versions" to null,
                    "POST $POLICY/restoration" to json("""{"base":0,"version":1,"reason":"Ticket 7"}"""),
                    "GET $UNITS" to null,
                    "PUT $UNITS/north" to json(NAMED),
                    "DELETE $UNITS/north" to null,
                    "GET $GROUPS" to null,
                    "POST $GROUPS" to json(NAMED),
                    "PUT $GROUPS/$id" to json(NAMED),
                    "DELETE $GROUPS/$id" to null,
                    "GET $GROUPS/$id/members" to null,
                    "PUT $GROUPS/$id/members/$id" to null,
                    "DELETE $GROUPS/$id/members/$id" to null,
                    "GET $ASSIGNMENTS" to null,
                    "POST $ASSIGNMENTS" to json(grant),
                    "DELETE $ASSIGNMENTS/$id" to null,
                    "PUT $ASSIGNMENTS/$id/decision" to json("""{"isApproved":true}"""),
                    "GET admin/me/assignments" to null,
                    "POST admin/me/emergencies" to json(emergency),
                    "GET admin/audit" to null,
                    "GET $SETTINGS" to null,
                    "PUT $SETTINGS" to json("""{"revision":0}"""),
                    "POST admin/ownership" to sent(CODE to AuthService.OWNER_CODE),
                    "DELETE $ME" to null,
                )
                bench.revoke("policies")
                admin.answers(calls).shouldBeUnavailable()
            }
        }

        test("is told to a user by what changes or tells something") {
            WebBench.serve { bench ->
                bench.accounts.account()
                val app = bench.register(shop())
                val user = bench.signedIn()
                val request = app.authorize().request()
                val id = Uuid.random()
                val other = bench.signedIn()
                val access = app.tokensFor(other).text(ACCESS)
                listOf("audit", "consents", "messages", "identifiers", "passkeys").forEach(bench::revoke)
                val calls = listOf(
                    "GET $ME" to null,
                    "GET me/data" to null,
                    "PUT me/password" to sent("current" to PASSWORD, "next" to NEXT),
                    "POST $PROOFS" to null,
                    "POST $PROOF" to sent(PHRASE_FIELD to PASSWORD),
                    "POST $TOTP" to sent(LABEL to PHONE),
                    "POST $PASSKEYS" to null,
                    "DELETE $PASSKEYS/$id" to null,
                    "POST $RECOVERY" to null,
                    "GET $APPLICATIONS" to null,
                    "DELETE $APPLICATIONS/$SHOP" to null,
                    "POST $LOGINS" to credentials(),
                    "POST $RESETS" to sent(EMAIL to ADDRESS),
                )
                user.answers(calls).shouldBeUnavailable()
                app.userInfo(access).status shouldBe UNAVAILABLE
                listOf("authorizations", "attempts", "tickets").forEach(bench::revoke)
                val tokens = listOf(
                    "POST $DESCRIPTION" to sent(TOKEN to request),
                    "POST $CANCELLATION" to sent(TOKEN to request),
                    "POST $DECISION" to sent(TOKEN to request),
                    "POST $LOGINS/passkey" to null,
                    "POST $FACTOR" to sent(ATTEMPT to UNKNOWN_TICKET, "method" to "totp", CODE to "123456"),
                    "POST $PROVING" to sent(ATTEMPT to UNKNOWN_TICKET, "method" to "totp", CODE to "123456"),
                    "POST $REGISTRATIONS/verification" to sent(TOKEN to UNKNOWN_TICKET, PHRASE_FIELD to PASSWORD),
                    "POST $RESETS/confirmation" to sent(TOKEN to UNKNOWN_TICKET, PHRASE_FIELD to PASSWORD),
                )
                user.answers(tokens).shouldBeUnavailable()
            }
        }

        test("is told to an app by every endpoint") {
            WebBench.serve { bench ->
                val app = bench.register(shop())
                bench.revoke("clients")
                val fields = listOf(TOKEN to UNKNOWN_TICKET, App.CLIENT to SHOP)
                val answers = listOf(
                    app.authorize(),
                    app.push(),
                    app.logout(App.CLIENT to SHOP),
                    app.post("token/introspection", fields),
                    app.post("token/revocation", fields),
                )
                answers.map(Answer::status).toSet() shouldBe setOf(UNAVAILABLE)
            }
        }

        test("leaves an app without keys it has not seen before") {
            WebBench.serve { bench ->
                val app = bench.register(shop())
                bench.revoke("keysets")
                app.get("/auth/t-${bench.accounts.tenantId}/keys").status shouldBe UNAVAILABLE
                app.token(App.CLIENT to SHOP, App.GRANT to "refresh_token").status shouldBe UNAVAILABLE
                app.logout().status shouldBe UNAVAILABLE
                app.userInfo("no-token").status shouldBe REFUSED
            }
        }
    }
})
