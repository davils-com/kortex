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
import com.davils.kortex.addon.authservice.internal.grant.Code
import com.davils.kortex.addon.authservice.internal.grant.Codes
import com.davils.kortex.addon.authservice.internal.grant.Grant
import com.davils.kortex.addon.authservice.internal.grant.Grants
import com.davils.kortex.addon.authservice.internal.grant.RedeemedCode
import com.davils.kortex.addon.authservice.internal.login.Toolbox
import com.davils.kortex.addon.authservice.internal.oauth.OAuthFault
import com.davils.kortex.addon.authservice.internal.oauth.Parameters
import com.davils.kostgres.core.transaction.Transaction
import com.davils.krypt.core.SecretText
import com.davils.krypt.core.algorithm.DigestAlgorithm
import com.davils.krypt.core.encoding.Base64
import com.davils.krypt.core.encoding.Base64Alphabet
import kotlinx.io.bytestring.encodeToByteString
import kotlin.uuid.Uuid

private val verifiers: Regex = Regex("[A-Za-z0-9._~-]{43,128}")

internal class CodeGranting(
    private val tenant: Uuid,
    private val tools: Toolbox,
    private val renewal: Renewal,
) : Granting {
    override val kind: GrantKind get() = GrantKind.AuthorizationCode

    override suspend fun grant(
        transaction: Transaction,
        client: OAuthClient,
        parameters: Parameters,
    ): Outcome<IssuedTokens, OAuthFault> {
        val digest = parameters["code"]?.let { code -> tools.tokens.digestOrNull(SecretText.of(code)) }
        val at = tools.clock.now()
        val redeemed = digest?.let { found -> Codes(transaction, tenant).redeem(found, at) }
        val grant = redeemed?.let { found -> grantOf(transaction, found, client) }
        val isGranted = grant != null && isBound(redeemed.code, parameters)
        if (!isGranted) return Outcome.Failure(OAuthFault.refusedGrant)
        val issued = IssuedTokens(
            holder = Holder.of(grant, grant.scopes),
            grant = grant,
            nonce = redeemed.code.nonce,
            refresh = renewal.first(transaction = transaction, client = client, grant = grant),
        )
        return Outcome.Success(issued)
    }

    private suspend fun grantOf(transaction: Transaction, redeemed: RedeemedCode, client: OAuthClient): Grant? {
        val grants = Grants(transaction, tenant)
        val grant = grants.find(redeemed.code.grant, tools.clock.now())
        val isStolen = !redeemed.isFirst && grant != null
        if (isStolen) renewal.end(transaction, grant)
        val isUsable = redeemed.isFirst && !redeemed.isExpired
        return grant.takeIf { isUsable && grant?.client == client.id }
    }

    private suspend fun isBound(code: Code, parameters: Parameters): Boolean {
        val verifier = parameters["code_verifier"].orEmpty()
        if (!verifiers.matches(verifier)) return false
        val digest = tools.crypto.digests.digest(
            data = verifier.encodeToByteString(),
            algorithm = DigestAlgorithm.Sha256,
        )
        val challenge = Base64.encode(bytes = digest, alphabet = Base64Alphabet.Url, padding = false)
        return challenge == code.challenge && parameters["redirect_uri"] == code.redirect
    }
}
