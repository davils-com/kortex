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

@file:OptIn(DavilsInternal::class)

package com.davils.kortex.addon.authservice.internal.configuration

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.getOrNull
import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.addon.authservice.AuthAgent
import com.davils.kortex.addon.authservice.ClientAuthentication
import com.davils.kortex.addon.authservice.GrantKind
import com.davils.kortex.addon.authservice.Limits
import com.davils.kortex.addon.authservice.OAuthClient
import com.davils.kortex.addon.authservice.ViolationCodes
import com.davils.krypt.jose.JsonValue
import com.davils.krypt.jose.StrictJson
import kotlinx.io.bytestring.encodeToByteString
import kotlin.reflect.KProperty
import kotlin.uuid.Uuid

private const val LONGEST_ADDRESS: Int = 2_000
private const val LONGEST_PEER: Int = 200
private const val PEER: String = "spiffe://"
private const val WORDS: String = "must be at most ${Limits.MAX_SCOPES} words without spaces"
private const val LOOPBACK: String = """(?:127\.0\.0\.1|\[::1]|localhost)"""
private val ids: Regex = Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,99}")
private val scopes: Regex = Regex("""[\x21\x23-\x5B\x5D-\x7E]{1,100}""")
private val secureAddresses: Regex = Regex("https://[^/?#@]+(?:[/?][^#]*)?")
private val loopbackAddresses: Regex = Regex("http://$LOOPBACK(?::[0-9]{1,5})?(?:[/?][^#]*)?")
private val appAddresses: Regex = Regex("""[a-z][a-z0-9+-]*(?:\.[a-z0-9+-]+)+:/[^#]*""")
private val confidential: Set<GrantKind> = setOf(GrantKind.ClientCredentials, GrantKind.TokenExchange)

internal fun isRedirect(address: String): Boolean {
    val isPlain = address.length <= LONGEST_ADDRESS && address.all { character -> character in '!'..'~' }
    return isPlain && listOf(secureAddresses, loopbackAddresses, appAddresses).any { form -> form.matches(address) }
}

internal fun isLoopback(address: String): Boolean = loopbackAddresses.matches(address)

internal fun ValidationScope.clientRules(client: OAuthClient) {
    title(client::name, client.name)
    refusing(client::id, "must be letters, digits, '.', '_' and '-', but no UUID") {
        ids.matches(client.id) && Uuid.parseOrNull(client.id) == null
    }
    refusing(client::scopes, WORDS) { areWords(client.scopes) }
    refusing(client::audiences, WORDS) { areWords(client.audiences) }
    val addresses = "must be https, an address of the own device or of an app, without a fragment"
    refusing(client::redirects, addresses) { areAddresses(client.redirects) }
    refusing(client::logoutRedirects, addresses) { areAddresses(client.logoutRedirects) }
    refusing(client::redirects, "must not be empty for users to sign in") {
        GrantKind.AuthorizationCode !in client.grants || client.redirects.isNotEmpty()
    }
    refusing(client::authentication, "must not be None for a client that acts without a user") {
        client.authentication != ClientAuthentication.None || client.grants.none { grant -> grant in confidential }
    }
    refusing(client::keys, "must be a JSON Web Key Set for the authentication Key, and nothing otherwise") {
        val isKeyed = client.authentication == ClientAuthentication.Key
        isKeySet(client.keys) == isKeyed && (isKeyed || client.keys == null)
    }
    refusing(client::peer, "must be a SPIFFE ID for the authentication Peer, and nothing otherwise") {
        val isProven = client.authentication == ClientAuthentication.Peer
        isPeer(client.peer) == isProven && (isProven || client.peer == null)
    }
}

internal fun ValidationScope.agentRules(agent: AuthAgent) {
    refusing(agent::peer, "must be a SPIFFE ID") { isPeer(agent.peer) }
    refusing(agent::audience, WORDS) { areWords(setOf(agent.audience)) }
    refusing(agent::targets, WORDS) { areWords(agent.targets) }
}

private fun isPeer(id: String?): Boolean = id != null && id.startsWith(PEER) && id.length <= LONGEST_PEER

private fun isKeySet(keys: String?): Boolean {
    val document = keys?.let { text -> StrictJson.decodeObject(text.encodeToByteString()).getOrNull() }
    return document?.get("keys") is JsonValue.Array
}

private fun areWords(words: Set<String>): Boolean =
    words.size <= Limits.MAX_SCOPES && words.all { word -> scopes.matches(word) }

private fun areAddresses(addresses: List<String>): Boolean =
    addresses.size <= Limits.MAX_REDIRECTS && addresses.all(::isRedirect)

private inline fun ValidationScope.refusing(property: KProperty<*>, rule: String, isMet: () -> Boolean) {
    if (!isMet()) fail(property, rule, ViolationCodes.INVALID_CLIENT)
}
