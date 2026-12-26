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

package com.davils.kortex.testing.internal

import com.davils.kortex.addon.authguard.Assurance
import com.davils.kortex.testing.TestIssuer
import com.davils.krypt.core.algorithm.KeyType
import com.davils.krypt.jose.JoseKey
import com.davils.krypt.jose.JsonValue
import com.davils.krypt.jose.jwk.JsonWebKeys
import com.davils.krypt.jose.jwk.JwkSet
import com.davils.krypt.jose.jws.JwsAlgorithm
import com.davils.krypt.jose.jwt.Jwt
import com.davils.krypt.jose.jwt.jwtClaims
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.primitive.key.KeyPair
import kotlin.time.Clock
import kotlin.time.Duration

internal class IssuedTokens private constructor(
    private val crypto: Crypto,
    private val pair: KeyPair,
    private val state: IssuerState,
) {
    fun keys(): String {
        val key = JsonWebKeys(crypto).of(pair.publicKey, KEY_ID, algorithm = "ES256")
        return JwkSet(listOf(key)).encode()
    }

    suspend fun sign(
        user: String,
        audience: String,
        assurance: Assurance,
        lifetime: Duration,
        scopes: Set<String>,
    ): String {
        val now = Clock.System.now()
        val until = now + lifetime
        val session = state.sessionOf(user)
        val facts = mapOf(
            "client_id" to "test-app",
            "scope" to scopes.joinToString(" "),
            "sid" to session,
            "grant_id" to session,
            "acr" to assurance.reference,
        )
        val claims = jwtClaims {
            issuer = ISSUER
            tokenSubject = user
            this.audience = listOf(audience)
            issuedAt = minOf(a = now, b = until)
            expiresAt = until
            claim("auth_time", JsonValue.Integer(now.epochSeconds))
            facts.forEach { (name, value) -> claim(name, JsonValue.Text(value)) }
        }
        val key = JoseKey.Private(pair.privateKey, KEY_ID)
        return Jwt(crypto).sign(claims = claims, key = key, algorithm = JwsAlgorithm.ES256, type = "at+jwt")
    }

    override fun toString(): String = "IssuedTokens"

    companion object {
        const val ADDRESS: String = "https://auth.test/auth"
        const val ISSUER: String = "$ADDRESS/${TestIssuer.TENANT}"
        private const val KEY_ID: String = "test"

        suspend fun create(state: IssuerState): IssuedTokens {
            val crypto = Crypto()
            return IssuedTokens(crypto = crypto, pair = crypto.keys.generate(KeyType.P256), state = state)
        }
    }
}
