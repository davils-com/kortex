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

package com.davils.kortex.example.people

import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.core.configuration.Materials
import com.davils.kortex.example.operator.FleetPlan
import com.davils.kortex.example.operator.Notes
import com.davils.krypt.core.RandomSource
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlin.time.Clock

private const val PHRASE_BYTES: Int = 24
private const val OWNER_CODE: String = "auth/owner"
private const val PHRASE: String = "password"
private const val ATTEMPT: String = "attempt"
private const val CODE: String = "code"
private const val ID: String = "id"
private const val CUSTOMER: String = """{"name":"customer","title":"Customer","allow":[{"permission":"payment.pay",
    "conditions":[{"kind":"number","name":"amount","most":"50000"}]}]}"""

internal fun sent(vararg fields: Pair<String, String>): JsonObject =
    JsonObject(fields.toMap().mapValues { (_, value) -> JsonPrimitive(value) })

internal class People(
    private val places: Places,
    private val crowd: Crowd,
    private val materials: Materials,
    private val clock: Clock,
    private val notes: Notes,
) {
    private val app: AuthenticatorApp = AuthenticatorApp(materials.crypto)
    private val model: PeopleModel = places.model
    private val root: String = "/auth/${model.tenant}"

    suspend fun join(name: String) {
        val isName = FleetPlan.names.matches(name)
        if (!isName) return notes.refuse("join needs a name of lower-case letters, digits and hyphens")
        val known = crowd.find(name)
        places.page(model.login, known).use { page ->
            if (known != null) returned(page, known)
            if (known == null) registered(page, name)
        }
    }

    suspend fun own(name: String) {
        val owner = crowd.named(name) ?: return
        val secret = materials.secret(OWNER_CODE).getOrNull()
        val code = secret?.reveal { text -> text.concatToString() }.orEmpty()
        places.page(model.login, owner).use { page ->
            val owned = page.post("$root/admin/ownership", sent(CODE to code))
            val present = page.get("$root/admin/policy")
            val version = present.text("version").ifEmpty { "0" }
            val policy = """{"base":$version,"reason":"The first customers","roles":[$CUSTOMER]}"""
            val published = page.put("$root/admin/policy", Json.parseToJsonElement(policy).jsonObject)
            told(owned, "$name owns ${model.tenant}")
            told(published, "a customer may pay up to 500.00 EUR at once")
        }
    }

    suspend fun trust(owner: String, name: String) {
        val giving = crowd.named(owner) ?: return
        places.page(model.login, giving).use { page ->
            val id = idOf(page, name)
            val assignment = """{"subject":{"kind":"user","id":"$id"},"grant":{"role":"customer"},"reason":"Asked"}"""
            val given = page.post("$root/admin/assignments", Json.parseToJsonElement(assignment).jsonObject)
            told(given, "$name is a customer now")
        }
    }

    suspend fun distrust(owner: String, name: String) {
        val taking = crowd.named(owner) ?: return
        places.page(model.login, taking).use { page ->
            val asked = mapOf("subjectKind" to "user", "subject" to idOf(page, name), "role" to "customer")
            val listed = page.get("$root/admin/assignments", asked)
            val active = listed.list("assignments").filter { found -> Reply.textOf(found, "state") == "active" }
            val ended = active.map { found -> page.delete("$root/admin/assignments/${Reply.textOf(found, ID)}") }
            val isEnded = ended.isNotEmpty() && ended.all(Reply::isDone)
            if (isEnded) notes.note("$name is no customer any more")
            if (!isEnded) notes.refuse("$name was no customer: $listed")
        }
    }

    override fun toString(): String = "People($places)"

    private suspend fun idOf(page: Page, name: String): String {
        val found = page.get("$root/admin/users", mapOf("name" to name))
        val user = found.list("users").firstOrNull()
        return user?.let { known -> Reply.textOf(known, ID) }.orEmpty()
    }

    private suspend fun registered(page: Page, name: String) {
        val phrase = RandomSource.Secure.bytes(PHRASE_BYTES).toHexString()
        val account = page.post("$root/registrations", sent("username" to name, PHRASE to phrase))
        val attempt = page.post("$root/logins", sent("name" to name, PHRASE to phrase)).text(ATTEMPT)
        val offer = page.post("$root/logins/totp", sent(ATTEMPT to attempt, "label" to "Phone"))
        val secret = offer.text("secret")
        if (secret.isEmpty()) return notes.refuse("$name is not registered: $account")
        val code = app.codeOf(secret, clock.now())
        val confirmed = page.post("$root/logins/totp/confirmation", sent(ATTEMPT to attempt, CODE to code))
        val person = Person(name = name, password = phrase, secret = secret, cookies = page.cookies)
        if (confirmed.isDone) crowd.keep(person)
        told(confirmed, "$name joined with an authenticator app and is signed in")
    }

    private suspend fun returned(page: Page, person: Person) {
        val asked = page.post("$root/logins", sent("name" to person.name, PHRASE to person.password))
        val code = app.codeOf(person.secret, clock.now())
        val factor = sent(ATTEMPT to asked.text(ATTEMPT), "method" to "totp", CODE to code)
        val confirmed = page.post("$root/logins/factor", factor)
        if (confirmed.isDone) crowd.keep(person.with(page.cookies))
        told(confirmed, "${person.name} is signed in again")
    }

    private fun told(reply: Reply, line: String) {
        if (reply.isDone) notes.note(line)
        if (!reply.isDone) notes.refuse("not done, $reply: $line")
    }
}
