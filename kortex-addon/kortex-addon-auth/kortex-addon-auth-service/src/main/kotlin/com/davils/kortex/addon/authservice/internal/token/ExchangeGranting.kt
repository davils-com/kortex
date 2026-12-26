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

package com.davils.kortex.addon.authservice.internal.token

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.map
import com.davils.kortex.addon.authservice.GrantKind
import com.davils.kortex.addon.authservice.OAuthClient
import com.davils.kortex.addon.authservice.internal.agent.Actor
import com.davils.kortex.addon.authservice.internal.oauth.OAuthFault
import com.davils.kortex.addon.authservice.internal.oauth.Parameters
import com.davils.kortex.addon.authservice.internal.oauth.Scopes
import com.davils.kostgres.core.transaction.Transaction

private const val ACCESS: String = "urn:ietf:params:oauth:token-type:access_token"

internal class ExchangeGranting(private val exchange: Exchange) : Granting {
    override val kind: GrantKind get() = GrantKind.TokenExchange

    override suspend fun grant(
        transaction: Transaction,
        client: OAuthClient,
        parameters: Parameters,
    ): Outcome<IssuedTokens, OAuthFault> {
        if (!areSupported(parameters)) return Outcome.Failure(unsupported)
        val exchanged = exchange.exchanged(
            transaction = transaction,
            actor = Actor(id = client.id, audience = client.id, targets = client.audiences),
            token = parameters["subject_token"].orEmpty(),
            audiences = parameters.audiences,
        ) { granted -> Scopes.narrowed(parameters, granted) }
        return exchanged.map { holder -> IssuedTokens(holder = holder, isExchanged = true) }
    }

    private fun areSupported(parameters: Parameters): Boolean {
        val isAccess = parameters["subject_token_type"] == ACCESS
        val wanted = parameters["requested_token_type"] ?: ACCESS
        return isAccess && wanted == ACCESS && parameters["actor_token"] == null
    }

    private companion object {
        private val unsupported: OAuthFault = OAuthFault.request("Only access tokens are exchanged for access tokens")
    }
}
