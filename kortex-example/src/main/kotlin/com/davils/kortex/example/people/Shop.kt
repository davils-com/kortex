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

import com.davils.kortex.example.operator.Notes
import com.davils.krypt.core.RandomSource
import com.davils.krypt.core.encoding.Base64
import com.davils.krypt.core.encoding.Base64Alphabet
import io.ktor.http.Url
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.security.MessageDigest

private const val VERIFIER_BYTES: Int = 32
private const val CLIENT: String = "shop"
private const val CREDITOR: String = "DE91100000000123456789"

internal class Shop(private val places: Places, private val crowd: Crowd, private val notes: Notes) {
    private val model: PeopleModel = places.model
    private val root: String = "/auth/${model.tenant}"

    suspend fun pay(name: String, key: String, amount: Long) {
        val person = crowd.named(name) ?: return
        val token = tokenOf(person)
        if (token.isEmpty()) return notes.refuse("$name is not signed in any more; join again")
        val purchase = JsonObject(
            mapOf(
                "amount" to JsonPrimitive(amount),
                "currency" to JsonPrimitive("EUR"),
                "creditor" to JsonPrimitive(CREDITOR),
            ),
        )
        val paid = places.page(model.payment).use { page ->
            page.put(path = "/checkout/$key", body = purchase, token = token)
        }
        if (paid.isDone) notes.note("$key of $name booked as ${paid.text("entry")}")
        if (!paid.isDone) notes.refuse("$key of $name is not booked: $paid")
    }

    override fun toString(): String = "Shop($places)"

    private suspend fun tokenOf(person: Person): String = places.page(model.login, person).use { page ->
        val verifier = textOf(RandomSource.Secure.bytes(VERIFIER_BYTES))
        val digest = MessageDigest.getInstance("SHA-256").digest(verifier.encodeToByteArray())
        val asked = mapOf(
            "response_type" to "code",
            "client_id" to CLIENT,
            "redirect_uri" to model.callback,
            "scope" to "openid permissions",
            "audience" to "payment",
            "state" to textOf(RandomSource.Secure.bytes(VERIFIER_BYTES)),
            "code_challenge" to textOf(digest),
            "code_challenge_method" to "S256",
        )
        val sentToLogin = page.get("$root/authorize", asked).location
        val request = sentToLogin.substringAfterLast('=')
        val decision = JsonObject(mapOf("token" to JsonPrimitive(request), "isAllowed" to JsonPrimitive(true)))
        val decided = page.post("$root/authorizations/decision", decision)
        val code = Url(decided.text("location")).parameters["code"].orEmpty()
        val exchanged = mapOf(
            "grant_type" to "authorization_code",
            "client_id" to CLIENT,
            "redirect_uri" to model.callback,
            "code" to code,
            "code_verifier" to verifier,
        )
        page.form("$root/token", exchanged).text("access_token")
    }

    private fun textOf(bytes: ByteArray): String =
        Base64.encode(bytes = bytes, alphabet = Base64Alphabet.Url, padding = false)
}
