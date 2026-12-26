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

import com.davils.kortex.addon.authservice.fixture.ADDRESS
import com.davils.kortex.addon.authservice.fixture.Browser
import com.davils.kortex.addon.authservice.fixture.CONFLICT
import com.davils.kortex.addon.authservice.fixture.CREATED
import com.davils.kortex.addon.authservice.fixture.DONE
import com.davils.kortex.addon.authservice.fixture.EMAIL
import com.davils.kortex.addon.authservice.fixture.FORBIDDEN
import com.davils.kortex.addon.authservice.fixture.ID
import com.davils.kortex.addon.authservice.fixture.INVALID
import com.davils.kortex.addon.authservice.fixture.LOGINS
import com.davils.kortex.addon.authservice.fixture.ME
import com.davils.kortex.addon.authservice.fixture.MISSING
import com.davils.kortex.addon.authservice.fixture.NEW_ADDRESS
import com.davils.kortex.addon.authservice.fixture.OK
import com.davils.kortex.addon.authservice.fixture.REFUSED
import com.davils.kortex.addon.authservice.fixture.SHOP
import com.davils.kortex.addon.authservice.fixture.WebBench
import com.davils.kortex.addon.authservice.fixture.credentials
import com.davils.kortex.addon.authservice.fixture.given
import com.davils.kortex.addon.authservice.fixture.sent
import com.davils.kortex.addon.authservice.fixture.shop
import com.davils.kortex.addon.authservice.fixture.signedIn
import com.davils.kortex.addon.authservice.fixture.told
import com.davils.kortex.addon.authservice.internal.account.AccountState
import com.davils.kortex.addon.authservice.internal.configuration.page
import com.davils.kortex.addon.authservice.internal.configuration.path
import com.davils.kortex.addon.authservice.internal.token.id
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.ktor.client.request.get
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlin.uuid.Uuid

private const val USERS: String = "admin/users"
private const val GROUPS: String = "admin/groups"
private const val POLICY: String = "admin/policy"
private const val ASSIGNMENTS: String = "admin/assignments"
private const val AUDIT: String = "admin/audit"
private const val INVITATIONS: String = "admin/invitations"
private const val HELD: String = "assignments"
private const val NAME: String = "name"
private const val ADA: String = "ada"
private const val NOWHERE: String = "nowhere"
private const val NEXT_PAGE: String = "next"
private const val LISTED: String = "users"
private const val USER: String = "user"
private const val AUDITOR: String = "platform.auditor"
private const val ACTIVE: String = "active"
private const val PEOPLE: Int = 3
private const val RICH: String = """{"base":0,"reason":"First roles","probingUntil":"2027-01-20T00:00:00Z",
    "exclusions":[["teller","auditor"]],"roles":[
    {"name":"auditor","title":"Auditor","allow":[{"permission":"auth.audit.read"}]},
    {"name":"teller","title":"Teller","description":"Pays back","includes":["basic"],"isApprovalRequired":true,
     "allow":[{"permission":"auth.accounts.read","conditions":[{"kind":"assurance","least":"Multiple"}]}],
     "deny":[{"permission":"auth.settings.write"}]},
    {"name":"basic","title":"Basic"}]}"""

private fun json(text: String): JsonObject = Json.parseToJsonElement(text).jsonObject

private fun grant(kind: String, id: String, role: String): JsonObject =
    json("""{"subject":{"kind":"$kind","id":"$id"},"grant":{"role":"$role"},"reason":"Ticket 7"}""")

private suspend fun Browser.pages(path: String, name: String, limit: Int): List<JsonElement> {
    var page = get("$path?limit=$limit")
    val entries = page.list(name).toMutableList()
    while (NEXT_PAGE in page.body) {
        page = get("$path?limit=$limit&after=${page.text(NEXT_PAGE)}")
        entries += page.list(name)
    }
    return entries
}

private suspend fun Browser.latest(asked: String): JsonObject {
    val entries = get("$AUDIT?$asked").list("entries")
    return entries.single().jsonObject
}

class WebAdminListTest : FunSpec({
    context("a list of an administrator") {
        test("comes in pages without a gap") {
            WebBench.serve { bench ->
                val admin = bench.administrator()
                val group = admin.post(GROUPS, sent(NAME to "First")).text(ID)
                repeat(PEOPLE) { index ->
                    admin.post(GROUPS, sent(NAME to "Group $index")).status shouldBe CREATED
                    val user = bench.accounts.account(name = "user$index")
                    admin.put("$GROUPS/$group/members/$user", json("{}")).status shouldBe DONE
                    val given = admin.post(ASSIGNMENTS, grant(kind = USER, id = "$user", role = AUDITOR))
                    given.status shouldBe CREATED
                }
                listOf(1, 2).forEach { limit ->
                    admin.pages(path = USERS, name = LISTED, limit = limit) shouldHaveSize PEOPLE + 1
                    admin.pages(path = GROUPS, name = "groups", limit = limit) shouldHaveSize PEOPLE + 1
                    admin.pages(path = "$GROUPS/$group/members", name = "members", limit = limit) shouldHaveSize PEOPLE
                    admin.pages(path = ASSIGNMENTS, name = HELD, limit = limit) shouldHaveSize PEOPLE + 1
                }
                bench.browser().post(LOGINS, credentials(name = NOWHERE)).status shouldBe REFUSED
                admin.latest("action=login.password&limit=1").containsKey(USER) shouldBe false
                val latest = admin.latest("limit=1")
                val place = "before=${latest.told("at")}&beforeId=${latest.told(ID)}"
                val older = admin.latest("limit=1&$place")
                older.told(ID) shouldNotBe latest.told(ID)
            }
        }

        test("is refused when the question cannot be read, and never told as if nothing was asked") {
            WebBench.serve { bench ->
                val admin = bench.administrator()
                listOf(
                    "$USERS?after=$NOWHERE",
                    "$USERS?state=$NOWHERE",
                    "$GROUPS?after=$NOWHERE",
                    "$ASSIGNMENTS?after=$NOWHERE",
                    "$ASSIGNMENTS?subjectKind=$NOWHERE&subject=a",
                    "$ASSIGNMENTS?subjectKind=user",
                    "$ASSIGNMENTS?subject=a",
                    "$AUDIT?user=$NOWHERE",
                    "$AUDIT?beforeId=$NOWHERE",
                ).forEach { path -> withClue(path) { admin.get(path).status shouldBe INVALID } }
                admin.get("$USERS/$NOWHERE").status shouldBe MISSING
                val typed = json("""{"revision":0,"registration":"close"}""")
                admin.put("admin/settings", typed).status shouldBe INVALID
            }
        }

        test("shows only the users of a state or a name") {
            WebBench.serve { bench ->
                val admin = bench.administrator()
                bench.accounts.account(name = ADA, state = AccountState.Waiting)
                listOf("waiting" to 1, ACTIVE to 1, "disabled" to 0).forEach { (state, count) ->
                    admin.get("$USERS?state=$state").list(LISTED) shouldHaveSize count
                }
                admin.get("$USERS?name=a%20b").list(LISTED) shouldHaveSize 0
                val user = bench.accounts.account(name = USER)
                listOf("disabled", ACTIVE).forEach { state ->
                    admin.put("$USERS/$user/state", sent("state" to state)).status shouldBe DONE
                    val listed = admin.get("$USERS?state=$state").list(LISTED)
                    listed.map { found -> Uuid.parse(found.jsonObject.told(ID)) } shouldContain user
                }
            }
        }
    }

    context("the roles of a tenant") {
        test("are told with everything that was written") {
            WebBench.serve { bench ->
                val admin = bench.administrator()
                val written = admin.put(POLICY, json(RICH))
                written.status shouldBe OK
                val read = admin.get(POLICY)
                read.body shouldBe written.body
                val teller = read.list("roles").first { role -> role.jsonObject.told(NAME) == "teller" }.jsonObject
                teller.told("isApprovalRequired") shouldBe "true"
                read.list("exclusions") shouldHaveSize 1
                admin.get("$POLICY?version=1").body shouldBe read.body
                admin.get("$POLICY?version=9").status shouldBe MISSING
                admin.put(POLICY, json("""{"base":1,"reason":"None","roles":[]}""")).status shouldBe OK
                admin.get("$POLICY/versions?before=2&limit=1").list("versions") shouldHaveSize 1
            }
        }

        test("wait for a second administrator where they need one") {
            WebBench.serve { bench ->
                val admin = bench.administrator()
                admin.put(POLICY, json(RICH)).status shouldBe OK
                val ada = bench.accounts.account(name = ADA)
                bench.accounts.authenticator(ada)
                val given = admin.post(ASSIGNMENTS, grant(kind = USER, id = "$ada", role = "platform.owner"))
                given.status shouldBe CREATED
                val hers = bench.strong(ADA)
                val user = bench.accounts.account(name = USER)
                val pending = List(2) {
                    val asked = admin.post(ASSIGNMENTS, grant(kind = USER, id = "$user", role = "teller"))
                    asked.text(ID)
                }
                val answers = pending.zip(listOf(true, false)).map { (id, isApproved) ->
                    hers.put("$ASSIGNMENTS/$id/decision", json("""{"isApproved":$isApproved}""")).text("state")
                }
                answers shouldBe listOf(ACTIVE, "refused")
                val again = hers.put("$ASSIGNMENTS/${pending.first()}/decision", json("""{"isApproved":true}"""))
                again.status shouldBe MISSING
            }
        }

        test("are given to the applications there are") {
            WebBench.serve { bench ->
                val admin = bench.administrator()
                bench.register(shop())
                val role = AUDITOR
                admin.post(ASSIGNMENTS, grant(kind = "client", id = SHOP, role = role)).status shouldBe CREATED
                admin.post(ASSIGNMENTS, grant(kind = "client", id = NOWHERE, role = role)).status shouldBe MISSING
            }
        }
    }

    context("an invitation") {
        test("goes to an address that is one and has no account") {
            WebBench.serve { bench ->
                val admin = bench.administrator()
                val ada = bench.accounts.account(name = ADA, email = NEW_ADDRESS)
                admin.post(INVITATIONS, sent(EMAIL to NEW_ADDRESS)).status shouldBe CONFLICT
                admin.post(INVITATIONS, sent(EMAIL to "no address")).status shouldBe INVALID
                val hers = bench.browser()
                hers.post(LOGINS, credentials(name = ADA)).status shouldBe OK
                hers.post(INVITATIONS, sent(EMAIL to ADDRESS)).status shouldBe FORBIDDEN
                admin.delete("$USERS/$ada/factors").status shouldBe DONE
                bench.accounts.mailed().map { (kind, _) -> kind } shouldBe listOf("factor-removed")
            }
        }
    }

    context("a user") {
        test("cannot leave where the service does not allow it") {
            WebBench.serve { bench ->
                bench.accounts.account()
                val user = bench.signedIn()
                bench.keepUsers()
                user.delete(ME).code shouldBe "notAllowed"
                user.get(ME).status shouldBe OK
            }
        }
    }

    context("a tenant that is not there") {
        test("has nothing to administer") {
            WebBench.serve { bench -> bench.browser(slug = NOWHERE).get(USERS).status shouldBe REFUSED }
        }
    }
})
