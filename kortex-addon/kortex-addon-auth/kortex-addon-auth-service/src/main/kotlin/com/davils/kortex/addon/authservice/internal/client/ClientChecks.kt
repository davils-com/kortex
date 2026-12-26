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

package com.davils.kortex.addon.authservice.internal.client

import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.addon.authservice.ClientAuthentication
import com.davils.kortex.addon.authservice.OAuthClient
import com.davils.kortex.addon.authservice.internal.login.Toolbox
import com.davils.kostgres.core.transaction.Transaction
import com.davils.krypt.core.SecretText
import com.davils.krypt.core.algorithm.DigestAlgorithm
import com.davils.krypt.jose.jwk.JsonWebKeys
import com.davils.krypt.jose.jws.JwsAlgorithm
import com.davils.krypt.jose.jwt.Jwt
import com.davils.krypt.jose.jwt.JwtClaims
import com.davils.krypt.jose.jwt.jwtValidator
import kotlinx.io.bytestring.encodeToByteString
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlin.uuid.Uuid

private val longest: Duration = 10.minutes
private val skew: Duration = 1.minutes

internal class ClientChecks(private val tools: Toolbox, private val issuer: String) {
    private val jwt: Jwt = Jwt(tools.crypto)
    private val webKeys: JsonWebKeys = JsonWebKeys(tools.crypto)

    suspend fun authenticate(transaction: Transaction, tenant: Uuid, proof: ClientProof): OAuthClient? {
        val clients = Clients(transaction, tenant)
        val client = clients.find(proof.client) ?: return null
        val isProven = when (proof) {
            is ClientProof.Named -> isNamed(client, proof.peer)
            is ClientProof.Secret -> holds(clients, client, proof.secret)
            is ClientProof.Assertion -> signed(clients, client, proof.token)
        }
        return client.takeIf { isProven }
    }

    private fun isNamed(client: OAuthClient, peer: String?): Boolean {
        val isPeer = client.authentication == ClientAuthentication.Peer && client.peer == peer
        return isPeer || client.authentication == ClientAuthentication.None
    }

    private suspend fun holds(clients: Clients, client: OAuthClient, secret: SecretText): Boolean {
        val digest = tools.tokens.digestOrNull(secret)
        val isExpected = client.authentication == ClientAuthentication.Secret
        return isExpected && digest != null && clients.holds(client.id, digest, tools.clock.now())
    }

    private suspend fun signed(clients: Clients, client: OAuthClient, token: String): Boolean {
        val decoded = webKeys.decodeSet(client.keys.orEmpty()).getOrNull()
        val usable = decoded?.keys.orEmpty().mapNotNull { key -> webKeys.key(key).getOrNull() }
        val validator = jwtValidator {
            ClientChecks.algorithms.forEach { algorithm -> algorithms(algorithm) }
            this.issuer = client.id
            clockSkew = skew
            audience(this@ClientChecks.issuer)
            require("sub", "jti")
        }
        val valid = jwt.validate(token = token, validator = validator, keys = usable).getOrNull()
        val isKeyed = client.authentication == ClientAuthentication.Key
        if (valid == null || !isKeyed) return false
        return isFirst(clients, client, valid.claims)
    }

    private suspend fun isFirst(clients: Clients, client: OAuthClient, claims: JwtClaims): Boolean {
        val until = claims.expiresAt ?: Instant.DISTANT_FUTURE
        val isShort = until <= tools.clock.now() + longest
        val isOwn = claims.subject == client.id && claims.audience == listOf(issuer)
        val id = claims.jwtId.orEmpty().encodeToByteString()
        val digest = tools.crypto.digests.digest(data = id, algorithm = DigestAlgorithm.Sha256)
        return isShort && isOwn && clients.claim(client.id, digest, until + skew)
    }

    companion object {
        val algorithms: List<JwsAlgorithm> = listOf(
            JwsAlgorithm.ES256,
            JwsAlgorithm.ES384,
            JwsAlgorithm.PS256,
            JwsAlgorithm.PS384,
            JwsAlgorithm.Ed25519,
        )
    }
}
