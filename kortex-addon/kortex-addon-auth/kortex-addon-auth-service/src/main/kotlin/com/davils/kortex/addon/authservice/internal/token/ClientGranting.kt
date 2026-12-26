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
import com.davils.kortex.addon.authservice.internal.oauth.OAuthFault
import com.davils.kortex.addon.authservice.internal.oauth.Parameters
import com.davils.kortex.addon.authservice.internal.oauth.Scopes
import com.davils.kostgres.core.transaction.Transaction

internal class ClientGranting : Granting {
    override val kind: GrantKind get() = GrantKind.ClientCredentials

    override suspend fun grant(
        transaction: Transaction,
        client: OAuthClient,
        parameters: Parameters,
    ): Outcome<IssuedTokens, OAuthFault> {
        val audiences = parameters.audiences.ifEmpty { client.audiences }
        val error = Scopes.refused.takeUnless { Scopes.areAllowed(parameters, client) }
            ?: Scopes.foreign.takeUnless { client.audiences.containsAll(audiences) }
        val holder = Holder(
            subject = client.id,
            client = client.id,
            scopes = Scopes.asked(parameters, client) - Scopes.standard,
            audiences = audiences,
        )
        return error?.let { found -> Outcome.Failure(found) } ?: Outcome.Success(IssuedTokens(holder))
    }
}
