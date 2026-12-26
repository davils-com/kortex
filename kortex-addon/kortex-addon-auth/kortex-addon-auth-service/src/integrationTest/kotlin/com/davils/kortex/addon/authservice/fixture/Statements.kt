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

import com.davils.kortex.addon.authservice.internal.client.ClientChecks
import com.davils.kortex.addon.authservice.internal.client.ClientProof
import com.davils.krypt.jose.JoseKey
import com.davils.krypt.jose.jws.JwsAlgorithm
import com.davils.krypt.jose.jwt.Jwt
import com.davils.krypt.jose.jwt.jwtClaims
import com.davils.krypt.primitive.key.KeyPair
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

internal class Statements(private val bench: LoginBench, private val pair: KeyPair) {
    private val checks: ClientChecks = ClientChecks(bench.tools, ISSUER)
    private var ids: Int = 0

    suspend fun token(
        lifetime: Duration? = 1.minutes,
        parties: List<String> = listOf(ISSUER),
        subject: String = ORDERS,
        key: KeyPair = pair,
        id: String = "id-${++ids}",
    ): String {
        val claims = jwtClaims {
            issuer = ORDERS
            tokenSubject = subject
            audience = parties
            expiresAt = lifetime?.let { pause -> bench.clock.now() + pause }
            jwtId = id
        }
        return Jwt(bench.tools.crypto).sign(
            claims = claims,
            key = JoseKey.Private(key.privateKey),
            algorithm = JwsAlgorithm.ES256,
        )
    }

    suspend fun accepts(proof: ClientProof): Boolean =
        bench.within { checks.authenticate(transaction = this, tenant = bench.tenantId, proof = proof) } != null

    suspend fun accepts(token: String): Boolean = accepts(ClientProof.Assertion(ORDERS, token))

    companion object {
        const val ISSUER: String = "https://example.org/auth/acme"
    }
}
