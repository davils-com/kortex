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

import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.addon.authservice.ClientAuthentication
import com.davils.kortex.addon.authservice.GrantKind
import com.davils.kortex.addon.authservice.OAuthClient
import com.davils.krypt.core.encoding.Base64
import com.davils.krypt.core.encoding.Base64Alphabet
import io.kotest.matchers.shouldBe
import io.ktor.http.Url
import kotlinx.io.bytestring.decodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

internal const val SHOP: String = "shop"
internal const val CALLBACK: String = "https://shop.example.org/callback"
internal const val GOODBYE: String = "https://shop.example.org/goodbye"
internal const val ORDERS: String = "orders"
internal const val PAYMENT: String = "payment"
internal const val OFFLINE: String = "openid offline_access"
internal const val DECISION: String = "authorizations/decision"
internal const val DESCRIPTION: String = "authorizations/description"
internal const val CANCELLATION: String = "authorizations/cancellation"
internal const val APPLICATIONS: String = "me/applications"
internal const val STEP: String = "step"
internal const val REDIRECT: String = "redirect"
internal const val LOCATION: String = "location"
internal const val ERROR: String = "error"
internal const val ACCESS: String = "access_token"
internal const val REFRESH: String = "refresh_token"
internal const val IDENTITY: String = "id_token"
internal const val INVALID_GRANT: String = "invalid_grant"
internal const val INVALID_CLIENT: String = "invalid_client"
internal const val INVALID_REQUEST: String = "invalid_request"
internal const val INVALID_SCOPE: String = "invalid_scope"
internal const val INVALID_TARGET: String = "invalid_target"
internal const val SEE_OTHER: Int = 303
internal const val CREATED: Int = 201
internal const val UNAVAILABLE: Int = 503

internal fun shop(
    isTrusted: Boolean = true,
    isSecondFactorRequired: Boolean = false,
    isPushRequired: Boolean = false,
): OAuthClient = OAuthClient(
    id = SHOP,
    name = "The shop",
    isTrusted = isTrusted,
    isSecondFactorRequired = isSecondFactorRequired,
    isPushRequired = isPushRequired,
    allowedRedirects = listOf(CALLBACK, "http://127.0.0.1/callback"),
    allowedLogoutRedirects = listOf(GOODBYE),
    allowedScopes = setOf("openid", "profile", EMAIL, "phone", "offline_access", "orders.read", "orders.cancel"),
    allowedAudiences = setOf(ORDERS, PAYMENT),
)

internal fun agent(
    id: String = ORDERS,
    authentication: ClientAuthentication = ClientAuthentication.Secret,
    keys: String? = null,
    peer: String? = null,
    to: String = PAYMENT,
): OAuthClient = OAuthClient(
    id = id,
    name = "An agent",
    authentication = authentication,
    keys = keys,
    peer = peer,
    allowedGrants = setOf(GrantKind.ClientCredentials, GrantKind.TokenExchange),
    allowedScopes = setOf("openid", "orders.read"),
    allowedAudiences = setOf(to),
)

internal fun Answer.parameter(name: String): String? = parameterOf(address = location, name = name)

internal fun parameterOf(address: String, name: String): String? = Url(address).parameters[name]

internal fun Answer.request(): String {
    status shouldBe SEE_OTHER
    return location.substringAfter("#authorization=", missingDelimiterValue = "")
}

internal suspend fun Browser.decide(request: String, isAllowed: Boolean = false): Answer =
    post(DECISION, JsonObject(mapOf(TOKEN to JsonPrimitive(request), "isAllowed" to JsonPrimitive(isAllowed))))

internal suspend fun App.codeFor(browser: Browser, vararg changed: Pair<String, String?>): String {
    val request = authorize(*changed).request()
    val decided = browser.decide(request)
    decided.text(STEP) shouldBe REDIRECT
    return checkNotNull(parameterOf(address = decided.text(LOCATION), name = CODE))
}

internal suspend fun App.tokensFor(browser: Browser, vararg changed: Pair<String, String?>): Answer {
    val answer = exchange(codeFor(browser, *changed))
    answer.status shouldBe OK
    return answer
}

internal fun claimsOf(token: String): JsonObject = partOf(token, 1)

internal fun headerOf(token: String): JsonObject = partOf(token, 0)

internal fun JsonObject.texts(name: String): List<String> =
    getValue(name).jsonArray.map { text -> text.jsonPrimitive.content }

private fun partOf(token: String, index: Int): JsonObject {
    val part = token.split('.')[index]
    val bytes = Base64.decode(text = part, alphabet = Base64Alphabet.Url, padding = false).getOrNull()
    return Json.parseToJsonElement(checkNotNull(bytes).decodeToString()).jsonObject
}
