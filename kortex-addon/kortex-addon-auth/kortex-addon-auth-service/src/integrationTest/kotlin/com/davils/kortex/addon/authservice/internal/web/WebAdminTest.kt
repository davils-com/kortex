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
import com.davils.kortex.addon.authservice.fixture.ACCESS
import com.davils.kortex.addon.authservice.fixture.ADDRESS
import com.davils.kortex.addon.authservice.fixture.Answer
import com.davils.kortex.addon.authservice.fixture.App
import com.davils.kortex.addon.authservice.fixture.CALLBACK
import com.davils.kortex.addon.authservice.fixture.CONFLICT
import com.davils.kortex.addon.authservice.fixture.CREATED
import com.davils.kortex.addon.authservice.fixture.DONE
import com.davils.kortex.addon.authservice.fixture.FORBIDDEN
import com.davils.kortex.addon.authservice.fixture.ID
import com.davils.kortex.addon.authservice.fixture.INVALID
import com.davils.kortex.addon.authservice.fixture.LOGINS
import com.davils.kortex.addon.authservice.fixture.ME
import com.davils.kortex.addon.authservice.fixture.MISSING
import com.davils.kortex.addon.authservice.fixture.NEW_ADDRESS
import com.davils.kortex.addon.authservice.fixture.OK
import com.davils.kortex.addon.authservice.fixture.PROOF_NEEDED
import com.davils.kortex.addon.authservice.fixture.REFUSED
import com.davils.kortex.addon.authservice.fixture.WebBench
import com.davils.kortex.addon.authservice.fixture.credentials
import com.davils.kortex.addon.authservice.fixture.part
import com.davils.kortex.addon.authservice.fixture.sent
import com.davils.kortex.addon.authservice.fixture.signedIn
import com.davils.kortex.addon.authservice.fixture.tokensFor
import com.davils.kortex.addon.authservice.fixture.told
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.ktor.client.request.header
import io.ktor.http.HttpHeaders
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlin.time.Duration.Companion.hours
import kotlin.uuid.Uuid

private const val ADA: String = "ada"
private const val USERS: String = "admin/users"
private const val POLICY: String = "admin/policy"
private const val UNITS: String = "admin/units"
private const val GROUPS: String = "admin/groups"
private const val ASSIGNMENTS: String = "admin/assignments"
private const val AUDIT: String = "admin/audit"
private const val SETTINGS: String = "admin/settings"
private const val NAME: String = "name"
private const val STATE: String = "state"
private const val VERSION: String = "version"
private const val ACTIVE: String = "active"
private const val READING: String = "auth.audit.read"
private const val EMERGENCIES: String = "admin/me/emergencies"
private const val OWN: String = "admin/me/assignments"
private const val HELD: String = "assignments"
private const val FORM: String = "registration"
private const val CLOSED: String = "closed"
private const val USER: String = "user"
private const val LAST_OWNER: String = "lastOwner"
private const val NOT_ALLOWED: String = "notAllowed"
private const val ROLES: String = """{"base":0,"reason":"First roles","roles":[
    {"name":"reader","title":"Reader","allow":[{"permission":"auth.audit.read"}]},
    {"name":"rescuer","title":"Rescuer","allow":[{"permission":"auth.accounts.*"}],"emergencyMinutes":30}
]}"""

private fun json(text: String): JsonObject = Json.parseToJsonElement(text).jsonObject

private fun grant(user: Uuid, role: String, kind: String = "standing"): JsonObject = json(
    """{"subject":{"kind":"user","id":"$user"},"kind":"$kind","grant":{"role":"$role"},"reason":"Ticket 7"}""",
)

private fun Answer.texts(path: Pair<String, String>): List<String> =
    list(path.first).map { entry -> entry.jsonObject.told(path.second) }

private val console: OAuthClient = OAuthClient(
    id = "console",
    name = "The console",
    isTrusted = true,
    allowedRedirects = listOf(CALLBACK),
    allowedScopes = setOf("openid", "auth.admin"),
)

class WebAdminTest : FunSpec({
    context("an administrator in a browser") {
        test("manages the users of the tenant") {
            WebBench.serve { bench ->
                val admin = bench.administrator()
                val ada = bench.accounts.account(name = ADA, email = NEW_ADDRESS)
                val at = "$USERS/$ada"
                val hers = bench.browser()
                hers.post(LOGINS, credentials(name = ADA)).status shouldBe OK
                admin.get(USERS).texts("users" to NAME) shouldContain ADA
                admin.get("$USERS?limit=1").body.keys shouldContain "next"
                admin.get("$USERS?name=$NEW_ADDRESS").texts("users" to ID) shouldContainExactly listOf(ada.toString())
                val details = admin.get(at)
                details.part(USER).told(STATE) shouldBe ACTIVE
                details.texts("identifiers" to "value") shouldContainExactlyInAnyOrder listOf(ADA, NEW_ADDRESS)
                admin.put("$at/state", sent(STATE to "disabled")).status shouldBe DONE
                hers.get(ME).status shouldBe REFUSED
                admin.put("$at/state", sent(STATE to ACTIVE)).status shouldBe DONE
                admin.delete("$at/sessions").status shouldBe DONE
                admin.delete("$at/factors").status shouldBe DONE
                admin.post("admin/invitations", sent("email" to ADDRESS)).status shouldBe DONE
                admin.delete(at).status shouldBe DONE
                admin.get(at).status shouldBe MISSING
                admin.get("$AUDIT?user=$ada").texts("entries" to "action") shouldContain "account.remove"
            }
        }

        test("gives roles directly, by a group and for an emergency") {
            WebBench.serve { bench ->
                val admin = bench.administrator()
                val ada = bench.accounts.account(name = ADA)
                bench.accounts.authenticator(ada)
                val hers = bench.strong(ADA)
                hers.get(AUDIT).code shouldBe NOT_ALLOWED
                admin.get("admin/permissions").texts("permissions" to NAME) shouldContain READING
                admin.put(POLICY, json(ROLES)).text(VERSION) shouldBe "1"
                val added = admin.post(GROUPS, sent(NAME to "Auditors"))
                added.status shouldBe CREATED
                val id = added.text(ID)
                admin.put("$GROUPS/$id", sent(NAME to "Readers")).text(NAME) shouldBe "Readers"
                val group = """"subject":{"kind":"group","id":"$id"}"""
                val toGroup = json("""{$group,"grant":{"role":"reader"},"reason":"Ticket 7"}""")
                admin.post(ASSIGNMENTS, toGroup).status shouldBe CREATED
                admin.put("$GROUPS/$id/members/$ada", json("{}")).status shouldBe DONE
                hers.get(AUDIT).status shouldBe OK
                admin.get("$GROUPS/$id/members").list("members") shouldHaveSize 1
                admin.delete("$GROUPS/$id/members/$ada").status shouldBe DONE
                hers.get(AUDIT).status shouldBe FORBIDDEN
                admin.delete("$GROUPS/$id").status shouldBe DONE
                admin.get(GROUPS).list("groups") shouldHaveSize 0

                val eligible = admin.post(ASSIGNMENTS, grant(user = ada, role = "rescuer", kind = "eligible"))
                hers.get(USERS).status shouldBe FORBIDDEN
                hers.get(OWN).list(HELD) shouldHaveSize 1
                val wanted = """{"assignment":"${eligible.text(ID)}","reason":"Outage","minutes":10}"""
                hers.post(EMERGENCIES, json(wanted)).status shouldBe CREATED
                hers.get(USERS).status shouldBe OK
                val given = admin.get("$ASSIGNMENTS?subjectKind=user&subject=$ada")
                given.texts(HELD to "kind") shouldContainExactlyInAnyOrder listOf("eligible", "emergency")
                admin.delete("$ASSIGNMENTS/${eligible.text(ID)}").text(STATE) shouldBe "ended"
                bench.accounts.clock.advance(1.hours)
            }
        }

        test("restores an earlier version of the roles and never overwrites a newer one") {
            WebBench.serve { bench ->
                val admin = bench.administrator()
                admin.put(POLICY, json(ROLES)).status shouldBe OK
                admin.put(POLICY, json(ROLES)).code shouldBe "stale"
                admin.put(POLICY, json("""{"base":1,"reason":"None","roles":[]}""")).status shouldBe OK
                val restored = admin.post("$POLICY/restoration", json("""{"base":2,"version":1,"reason":"Back"}"""))
                restored.text(VERSION) shouldBe "3"
                restored.texts("roles" to NAME) shouldContainExactly listOf("reader", "rescuer")
                admin.get("$POLICY?version=2").list("roles") shouldHaveSize 0
                admin.get("$POLICY/versions").texts("versions" to VERSION) shouldContainExactly listOf("3", "2", "1")
            }
        }

        test("keeps the units and the settings of the tenant") {
            WebBench.serve { bench ->
                val admin = bench.administrator()
                admin.put("$UNITS/north", sent(NAME to "North")).status shouldBe DONE
                admin.put("$UNITS/city", sent(NAME to "City", "parent" to "north")).status shouldBe DONE
                admin.get(UNITS).texts("units" to ID) shouldContainExactly listOf("city", "north")
                admin.delete("$UNITS/north").status shouldBe CONFLICT
                admin.delete("$UNITS/city").status shouldBe DONE
                val revision = admin.get(SETTINGS).text("revision")
                val strict = """{"revision":$revision,"$FORM":"$CLOSED","minimumLength":20}"""
                admin.put(SETTINGS, json(strict)).text(FORM) shouldBe CLOSED
                admin.put(SETTINGS, json(strict)).code shouldBe "stale"
                bench.accounts.clock.advance(1.hours)
                val form = bench.browser().get(FORM)
                form.text("mode") shouldBe CLOSED
            }
        }
    }

    context("a caller who may not") {
        test("learns why and changes nothing") {
            WebBench.serve { bench ->
                val admin = bench.administrator()
                val ada = bench.accounts.account(name = ADA)
                val at = "$USERS/$ada"
                bench.browser().get(USERS).status shouldBe REFUSED
                val hers = bench.browser()
                hers.post(LOGINS, credentials(name = ADA)).status shouldBe OK
                hers.get(USERS).code shouldBe NOT_ALLOWED
                admin.post(ASSIGNMENTS, grant(ada, "platform.auditor")).status shouldBe CREATED
                hers.get(USERS).code shouldBe "weakLogin"
                val foreign = bench.browser(origin = "https://evil.example.org")
                foreign.cookies.putAll(admin.cookies)
                foreign.delete(at).code shouldBe "foreignOrigin"
                admin.get(at).status shouldBe OK
                admin.get("$USERS/${Uuid.random()}").status shouldBe MISSING
                admin.post(ASSIGNMENTS, grant(ada, "nothing")).status shouldBe INVALID
                admin.get("$ASSIGNMENTS?subject=$ada").status shouldBe INVALID
                val own = admin.get(OWN)
                val first = own.list(HELD).first()
                admin.delete("$ASSIGNMENTS/${first.jsonObject.told(ID)}").code shouldBe LAST_OWNER
            }
        }
    }

    context("an application with an access token") {
        test("acts for the user with the scope auth.admin only") {
            WebBench.serve { bench ->
                val admin = bench.administrator()
                val app = bench.register(console)
                val path = "/auth/t-${bench.accounts.tenantId}/$USERS"
                val tokens = listOf("openid auth.admin", "openid").map { scope ->
                    app.tokensFor(admin, App.SCOPE to scope).text(ACCESS)
                }
                val answers = tokens.map { token ->
                    app.get(path) { header(key = HttpHeaders.Authorization, value = "Bearer $token") }
                }
                answers.map(Answer::status) shouldContainExactly listOf(OK, FORBIDDEN)
            }
        }
    }

    context("a user") {
        test("gets everything the tenant keeps about them after a fresh proof") {
            WebBench.serve { bench ->
                val account = bench.accounts.account(email = ADDRESS)
                val user = bench.signedIn()
                val data = user.get("me/data")
                data.part(USER).told(ID) shouldBe "$account"
                data.list("sessions") shouldHaveSize 1
                data.texts("activity" to "action") shouldContain "login.password"
                bench.accounts.clock.advance(1.hours)
                user.get("me/data").code shouldBe PROOF_NEEDED
                user.delete(ME).code shouldBe PROOF_NEEDED
            }
        }

        test("deletes the own account, which ends every session of it") {
            WebBench.serve { bench ->
                val _ = bench.accounts.account()
                val user = bench.signedIn()
                val other = bench.signedIn()
                user.delete(ME).status shouldBe DONE
                user.cookies.keys.filter { name -> name.endsWith("session") } shouldHaveSize 0
                other.get(ME).status shouldBe REFUSED
                bench.browser().post(LOGINS, credentials()).status shouldBe REFUSED
            }
        }

        test("who is the last owner has to stay") {
            WebBench.serve { bench ->
                val admin = bench.administrator()
                val refused = admin.delete(ME)
                refused.status shouldBe CONFLICT
                refused.code shouldBe LAST_OWNER
            }
        }
    }
})
