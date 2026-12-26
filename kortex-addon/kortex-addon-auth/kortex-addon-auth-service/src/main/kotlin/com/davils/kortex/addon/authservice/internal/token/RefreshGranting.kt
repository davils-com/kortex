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
import com.davils.kortex.addon.authservice.GrantKind
import com.davils.kortex.addon.authservice.OAuthClient
import com.davils.kortex.addon.authservice.internal.grant.Grant
import com.davils.kortex.addon.authservice.internal.grant.Grants
import com.davils.kortex.addon.authservice.internal.grant.RefreshToken
import com.davils.kortex.addon.authservice.internal.login.Toolbox
import com.davils.kortex.addon.authservice.internal.oauth.OAuthFault
import com.davils.kortex.addon.authservice.internal.oauth.Parameters
import com.davils.kortex.addon.authservice.internal.oauth.Scopes
import com.davils.kostgres.core.transaction.Transaction
import kotlin.uuid.Uuid

internal class RefreshGranting(
    private val tenant: Uuid,
    private val tools: Toolbox,
    private val renewal: Renewal,
) : Granting {
    override val kind: GrantKind get() = GrantKind.RefreshToken

    override suspend fun grant(
        transaction: Transaction,
        client: OAuthClient,
        parameters: Parameters,
    ): Outcome<IssuedTokens, OAuthFault> {
        val token = parameters["refresh_token"]?.let(RefreshToken::parseOrNull)
        val grant = token?.let { found -> grantOf(transaction, found, client) }
            ?: return Outcome.Failure(OAuthFault.refusedGrant)
        return issued(transaction = transaction, grant = grant, scopes = Scopes.narrowed(parameters, grant.scopes))
    }

    private suspend fun issued(
        transaction: Transaction,
        grant: Grant,
        scopes: Set<String>?,
    ): Outcome<IssuedTokens, OAuthFault> {
        if (scopes == null) return Outcome.Failure(Scopes.refused)
        val refresh = renewal.next(transaction, grant)
        return Outcome.Success(IssuedTokens(holder = Holder.of(grant, scopes), grant = grant, refresh = refresh))
    }

    private suspend fun grantOf(transaction: Transaction, token: RefreshToken, client: OAuthClient): Grant? {
        val digest = tools.tokens.digestOrNull(token.secret) ?: return null
        val found = Grants(transaction, tenant).find(token.grant, tools.clock.now())
        val grant = found?.takeIf { owned -> owned.client == client.id }
        val isStolen = grant != null && grant.refresh != digest
        if (isStolen) renewal.end(transaction, grant)
        return grant.takeUnless { isStolen }
    }
}
