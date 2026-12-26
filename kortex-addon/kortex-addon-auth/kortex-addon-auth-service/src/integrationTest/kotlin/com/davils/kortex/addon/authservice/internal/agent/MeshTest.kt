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

import com.davils.kortex.addon.authservice.AuthAgent
import com.davils.kortex.addon.authservice.AuthModel
import com.davils.kortex.addon.authservice.fixture.App
import com.davils.kortex.addon.authservice.fixture.AuthDatabase
import com.davils.kortex.addon.authservice.fixture.AuthService
import com.davils.kortex.addon.authservice.fixture.DONE
import com.davils.kortex.addon.authservice.fixture.FORBIDDEN
import com.davils.kortex.addon.authservice.fixture.LoginBench
import com.davils.kortex.addon.authservice.fixture.MISSING
import com.davils.kortex.addon.authservice.fixture.OK
import com.davils.kortex.addon.authservice.fixture.ORDERS
import com.davils.kortex.addon.authservice.fixture.PAYMENT
import com.davils.kortex.addon.authservice.fixture.Peer
import com.davils.kortex.addon.authservice.fixture.Post
import com.davils.kortex.addon.authservice.fixture.Servers
import com.davils.kortex.addon.authservice.fixture.TOKEN
import com.davils.kortex.addon.authservice.fixture.UNAVAILABLE
import com.davils.kortex.addon.authservice.fixture.claimsOf
import com.davils.kortex.addon.authservice.fixture.orThrow
import com.davils.kortex.addon.authservice.fixture.told
import com.davils.kortex.fixture.pki.TestPki
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.ktor.http.HttpMethod
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours

private const val DECLARED: String = "permissions"
private const val KNOWN: String = "tenants/${AuthService.TENANT}"
private const val UNKNOWN: String = "tenants/nowhere"
private const val OTHER: String = "tenants/other"
private const val TOKENS: String = "tokens"
private const val POLICY: String = "policy"
private const val RIGHTS: String = "rights"
private const val CHANGES: String = "changes"
private const val POSITION: String = "position"
private const val WHOLE: String = "isWhole"
private const val YES: String = "true"
private const val NO: String = "false"
private const val AFTER: String = "after"
private const val PAGE: String = "page"
private const val KIND: String = "kind"
private const val PERSON: String = "kind=user&subject=67e55044-10b1-426f-9247-bb680e5fe0c8"
private const val CANCELLING: String = "orders.cancel"
private const val FIRST: String = "a"
private const val HIGHEST: String = "999999999999999999"
private const val AMOUNT: String = """{"name":"amount","kind":"number"}"""
private const val MOST: Int = 2
private val validity: Duration = 1.hours

private fun asked(audience: String, token: String? = null): String {
    val fields = mapOf("audience" to audience) + listOfNotNull(token).associateBy { "subjectToken" }
    return "${JsonObject(fields.mapValues { (_, value) -> JsonPrimitive(value) })}"
}

private fun declared(name: String): String =
    """{"permissions":[{"name":"$name","title":"Cancel","isCritical":false,"attributes":[$AMOUNT]}]}"""

private suspend fun meshed(block: suspend (AuthDatabase, Peer, Peer) -> Unit) {
    val pki = TestPki.create()
    val model = AuthModel(
        party = AuthService.party,
        knownTenants = mapOf(AuthService.TENANT to "Acme"),
        knownAgents = listOf(
            AuthAgent(peer = pki.idOf(ORDERS).text, audience = ORDERS, allowedTargets = setOf(PAYMENT)),
        ),
    )
    val database = AuthDatabase(Servers.shared())
    AuthService.serve(model = model, database = database, pki = pki, configure = { sender = Post() }) { auth ->
        Peer.of(name = ORDERS, pki = pki, auth = auth) { orders ->
            Peer.of(name = PAYMENT, pki = pki, auth = auth) { payment -> block(database, orders, payment) }
        }
    }
}

private suspend fun Peer.token(tenant: String, body: String): Int {
    val answer = send(method = HttpMethod.Post, path = "$tenant/$TOKENS", body = body)
    return answer.status
}

private suspend fun Peer.declare(name: String): Int {
    val answer = send(method = HttpMethod.Put, path = DECLARED, body = declared(name))
    return answer.status
}

private suspend fun LoginBench.changed(subjects: List<String>) {
    subjects.forEach { subject ->
        execute(
            "insert into kortex_auth.changes (tenant, kind, subject, at) " +
                "values ('$tenantId', 'session', '$subject', '${clock.now()}')",
        )
    }
}

class MeshTest : FunSpec({
    context("an agent in the mesh") {
        test("learns the keys and the roles of the tenants there are") {
            meshed { database, orders, _ ->
                orders.get(KNOWN).text("name") shouldBe AuthService.TENANT
                orders.get(UNKNOWN).status shouldBe MISSING
                orders.get("$KNOWN/$POLICY").text("version") shouldBe "0"
                orders.get("$UNKNOWN/$POLICY").status shouldBe MISSING
                orders.get("$KNOWN/$RIGHTS?$PERSON").list("grants").size shouldBe 0
                orders.get("$UNKNOWN/$RIGHTS?$PERSON").status shouldBe MISSING
                database.revoke("tenants")
                listOf(OTHER, "$OTHER/$POLICY").forEach { path -> orders.get(path).status shouldBe UNAVAILABLE }
                orders.get("$OTHER/$RIGHTS?$PERSON").status shouldBe UNAVAILABLE
                orders.token(tenant = OTHER, body = asked(PAYMENT)) shouldBe UNAVAILABLE
            }
        }

        test("gets no token while the keys of the tenant cannot be read") {
            meshed { database, orders, _ ->
                database.revoke("keysets")
                orders.token(tenant = KNOWN, body = asked(PAYMENT)) shouldBe UNAVAILABLE
                orders.get(KNOWN).status shouldBe UNAVAILABLE
            }
        }

        test("gets a token of its own for the agents it may call and for no other") {
            meshed { _, orders, payment ->
                val given = orders.send(method = HttpMethod.Post, path = "$KNOWN/$TOKENS", body = asked(PAYMENT))
                given.status shouldBe OK
                val claims = claimsOf(given.text(TOKEN))
                claims.told("sub") shouldBe claims.told(App.CLIENT)
                claims.told("aud") shouldBe PAYMENT
                orders.token(tenant = KNOWN, body = asked("ledger")) shouldBe FORBIDDEN
                orders.token(tenant = KNOWN, body = asked(PAYMENT, token = "no token")) shouldBe FORBIDDEN
                orders.token(tenant = UNKNOWN, body = asked(PAYMENT)) shouldBe MISSING
                payment.token(tenant = KNOWN, body = asked(ORDERS)) shouldBe FORBIDDEN
            }
        }

        test("declares permissions that belong to no other agent") {
            meshed { database, orders, payment ->
                orders.declare(CANCELLING) shouldBe DONE
                orders.declare(CANCELLING) shouldBe DONE
                payment.declare(CANCELLING) shouldBe FORBIDDEN
                payment.declare("auth.audit.read") shouldBe FORBIDDEN
                database.revoke(DECLARED)
                orders.declare(CANCELLING) shouldBe UNAVAILABLE
            }
        }
    }

    context("the changes an agent asks for") {
        test("are only the new ones once it knows a position, and all that count otherwise") {
            meshed { database, orders, _ ->
                val first = orders.get(CHANGES)
                first.text(WHOLE) shouldBe YES
                val position = first.text(POSITION)
                orders.get(CHANGES, AFTER to position).text(WHOLE) shouldBe NO
                orders.get(CHANGES, AFTER to HIGHEST).text(WHOLE) shouldBe YES
                orders.get(CHANGES, AFTER to position, PAGE to "$position-0").text(WHOLE) shouldBe NO
                database.execute(
                    "insert into kortex_auth.changes (tenant, kind, subject, at) " +
                        "select id, unnest(array['session', 'keys']), 'a', now() from kortex_auth.tenants",
                )
                val told = orders.get(CHANGES, AFTER to position)
                val ends = told.list(CHANGES).map { change ->
                    change.jsonObject.told(KIND) to change.jsonObject.containsKey("until")
                }
                ends shouldContainAll listOf("session" to true, "keys" to false)
                database.revoke(CHANGES)
                orders.get(CHANGES).status shouldBe UNAVAILABLE
            }
        }

        test("come in pages that lose none") {
            AuthDatabase(Servers.shared()).migrated { database ->
                val bench = LoginBench.of(database)
                val log = ChangeLog(
                    database = bench.tenants,
                    clock = bench.clock,
                    validity = validity,
                    most = MOST,
                )
                val names = listOf(FIRST, "b", "c", "d", "e")
                bench.changed(names)
                val first = log.since(after = null, page = null).orThrow()
                val second = log.since(after = null, page = first.next).orThrow()
                val last = log.since(after = null, page = second.next).orThrow()
                last.next shouldBe null
                val pages = listOf(first, second, last).flatMap { page -> page.changes }
                pages.map { change -> change.subject } shouldContainExactly names
                listOf("", "1", "a-1", "1-a").forEach { page ->
                    val told = log.since(after = null, page = page).orThrow()
                    told.changes.first().subject shouldBe FIRST
                }
                bench.clock.advance(validity)
                val late = log.since(after = null, page = null).orThrow()
                late.changes.size shouldBe 0
            }
        }
    }
})
