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

package com.davils.kortex.addon.authservice.fixture

import com.davils.kortex.addon.authservice.OAuthClient
import com.davils.krypt.core.encoding.Base64
import com.davils.krypt.core.encoding.Base64Alphabet
import io.ktor.client.HttpClient
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.forms.submitForm
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.http.HttpHeaders
import io.ktor.http.Parameters
import java.security.MessageDigest

internal class App(private val http: HttpClient, private val slug: String, val client: OAuthClient) {
    val issuer: String get() = "${SoftKey.ORIGIN}/auth/$slug"

    private val root: String get() = "/auth/$slug"

    private val asked: Map<String, String?>
        get() = mapOf(
            "response_type" to "code",
            CLIENT to client.id,
            REDIRECT to client.redirects.first(),
            SCOPE to "openid",
            "state" to STATE,
            "nonce" to NONCE,
            "code_challenge" to challengeOf(VERIFIER),
            "code_challenge_method" to "S256",
        )

    suspend fun authorize(vararg changed: Pair<String, String?>, cookies: Map<String, String> = emptyMap()): Answer {
        val sent = cookies.map { (name, value) -> "$name=$value" }
        return get(path = "$root/authorize", parameters = asked + changed) {
            header(key = HttpHeaders.Cookie, value = sent.joinToString("; "))
        }
    }

    suspend fun push(vararg changed: Pair<String, String?>): Answer =
        post("authorize/requests", (asked + changed).toList())

    suspend fun token(vararg fields: Pair<String, String?>, basic: String? = null): Answer =
        post(path = TOKENS, fields = fields.toList(), basic = basic)

    suspend fun exchange(code: String, vararg changed: Pair<String, String?>): Answer {
        val fields = mapOf(
            GRANT to "authorization_code",
            CODE to code,
            REDIRECT to client.redirects.first(),
            "code_verifier" to VERIFIER,
            CLIENT to client.id,
        )
        return post(TOKENS, (fields + changed).toList())
    }

    suspend fun refresh(token: String, vararg changed: Pair<String, String?>): Answer {
        val fields = mapOf(GRANT to "refresh_token", "refresh_token" to token, CLIENT to client.id)
        return post(TOKENS, (fields + changed).toList())
    }

    suspend fun post(path: String, fields: List<Pair<String, String?>>, basic: String? = null): Answer {
        val form = Parameters.build {
            fields.forEach { (name, value) -> if (value != null) append(name, value) }
        }
        val response = http.submitForm(url = "$root/$path", formParameters = form) {
            if (basic != null) header(key = HttpHeaders.Authorization, value = basic)
        }
        return Answer.of(response)
    }

    suspend fun userInfo(token: String): Answer = get(path = "$root/userinfo") {
        header(key = HttpHeaders.Authorization, value = "Bearer $token")
    }

    suspend fun logout(vararg parameters: Pair<String, String?>): Answer =
        get(path = "$root/logout", parameters = parameters.toMap())

    suspend fun get(
        path: String,
        parameters: Map<String, String?> = emptyMap(),
        block: HttpRequestBuilder.() -> Unit = {},
    ): Answer {
        val response = http.get(path) {
            parameters.forEach { (name, value) -> if (value != null) parameter(key = name, value = value) }
            block()
        }
        return Answer.of(response)
    }

    companion object {
        const val VERIFIER: String = "a-verifier-of-pkce-that-is-long-enough-for-rfc-7636"
        const val STATE: String = "state of the app"
        const val NONCE: String = "nonce-of-the-app"
        const val CLIENT: String = "client_id"
        const val REDIRECT: String = "redirect_uri"
        const val SCOPE: String = "scope"
        const val GRANT: String = "grant_type"
        private const val TOKENS: String = "token"

        fun challengeOf(verifier: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(verifier.encodeToByteArray())
            return Base64.encode(bytes = digest, alphabet = Base64Alphabet.Url, padding = false)
        }

        fun basicOf(id: String, secret: String): String = "Basic " + Base64.encode("$id:$secret".encodeToByteArray())
    }
}
