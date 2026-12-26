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

package com.davils.kortex.addon.authservice.internal.authorization

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.addon.authservice.OAuthClient
import com.davils.kortex.addon.authservice.TokenAlgorithm
import com.davils.kortex.addon.authservice.internal.client.Clients
import com.davils.kortex.addon.authservice.internal.key.KeyChain
import com.davils.kortex.addon.authservice.internal.login.Guard
import com.davils.kortex.addon.authservice.internal.login.Origin
import com.davils.kortex.addon.authservice.internal.login.Records
import com.davils.kortex.addon.authservice.internal.login.Toolbox
import com.davils.kortex.addon.authservice.internal.oauth.Addresses
import com.davils.kortex.addon.authservice.internal.oauth.OAuthFault
import com.davils.kortex.addon.authservice.internal.oauth.Parameters
import com.davils.kortex.addon.authservice.internal.oauth.TokenRules
import com.davils.kortex.addon.authservice.internal.session.SessionRules
import com.davils.kortex.addon.authservice.internal.session.Sessions
import com.davils.kortex.addon.authservice.internal.store.TenantDatabase
import com.davils.kortex.addon.authservice.internal.tenant.Tenant
import com.davils.kortex.addon.authservice.internal.token.Claims
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.transaction.Transaction
import com.davils.krypt.jose.JsonValue
import com.davils.krypt.jose.StrictJson
import com.davils.krypt.jose.jws.Jws
import kotlin.uuid.Uuid

private const val ENDED: String = "session.end"

internal class Leaving(
    private val owner: Tenant,
    private val database: TenantDatabase,
    private val tools: Toolbox,
    private val rules: TokenRules,
    private val sessions: SessionRules,
    private val guard: Guard,
) {
    private val jws: Jws = Jws(tools.crypto)

    suspend fun leave(parameters: Parameters, keys: KeyChain, origin: Origin): Outcome<Beginning, DatabaseFailure> {
        val hint = parameters["id_token_hint"]?.let { token -> hintOf(token, keys) }
        val address = parameters["post_logout_redirect_uri"]
        return database.write(owner.id) {
            val named = parameters["client_id"] ?: hint?.client
            val client = named?.let { id -> Clients(this, owner.id).find(id) }
            val isOwn = hint == null || hint.client == client?.id
            val isKnown = address == null || isGoodbye(client, address)
            val isValid = isOwn && isKnown
            if (isValid) hint?.let { found -> end(found, origin) }
            val location = address?.takeIf { hint != null }?.let { known ->
                Addresses.with(known, listOf("state" to parameters["state"]))
            }
            Beginning.Redirected(location ?: rules.home).takeIf { isValid } ?: Beginning.Refused(unknownAddress)
        }
    }

    private suspend fun Transaction.end(hint: Hint, origin: Origin) {
        val at = tools.clock.now()
        val sessions = Sessions(transaction = this, tenant = owner.id, rules = sessions)
        val isEnded = sessions.end(id = hint.session, account = hint.account, at = at)
        val step = guard.step(transaction = this, tenant = owner.id, account = "${hint.account}", origin = origin)
        val records = Records(transaction = this, tools = tools, step = step)
        val details = mapOf("client" to hint.client)
        if (isEnded) records.audit(action = ENDED, outcome = "client", account = hint.account, details = details)
    }

    private suspend fun hintOf(token: String, keys: KeyChain): Hint? {
        val algorithms = TokenAlgorithm.entries.map(TokenAlgorithm::signature).toSet()
        val verified = jws.verify(text = token, keys = keys.verifying, algorithms = algorithms).getOrNull()
        val claims = verified?.let { found -> StrictJson.decodeObject(found.payload).getOrNull() }
        val isIdentity = verified != null && verified.header["typ"] == JsonValue.Text("JWT")
        return claims.takeIf { isIdentity }?.let { found -> hintOf(found) }
    }

    private fun isGoodbye(client: OAuthClient?, address: String): Boolean =
        client != null && Addresses.isKnown(address, client.logoutRedirects)

    private fun hintOf(claims: JsonValue.Object): Hint? {
        val told = { name: String -> (claims[name] as? JsonValue.Text)?.value }
        val account = told(Claims.SUBJECT)?.let(Uuid::parseOrNull)
        val session = told(Claims.SESSION)?.let(Uuid::parseOrNull)
        val client = told(Claims.PARTY)?.takeIf { told("iss") == rules.issuerOf(owner) }
        if (account == null || session == null || client == null) return null
        return Hint(client = client, account = account, session = session)
    }

    private class Hint(val client: String, val account: Uuid, val session: Uuid)

    private companion object {
        private val unknownAddress: OAuthFault =
            OAuthFault.request("The post_logout_redirect_uri is not one of the client")
    }
}
