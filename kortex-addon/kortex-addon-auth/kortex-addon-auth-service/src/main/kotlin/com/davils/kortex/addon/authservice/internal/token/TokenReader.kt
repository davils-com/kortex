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

import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.addon.authservice.TokenAlgorithm
import com.davils.kortex.addon.authservice.internal.key.KeyChain
import com.davils.kortex.addon.authservice.internal.oauth.TokenRules
import com.davils.kortex.addon.authservice.internal.tenant.Tenant
import com.davils.krypt.jose.jwt.Jwt
import com.davils.krypt.jose.jwt.JwtClaims
import com.davils.krypt.jose.jwt.jwtValidator
import com.davils.krypt.primitive.Crypto

internal class TokenReader(
    private val tenant: Tenant,
    private val rules: TokenRules,
    private val keys: KeyChain,
    crypto: Crypto,
) {
    private val jwt: Jwt = Jwt(crypto)

    suspend fun read(token: String, audiences: Set<String>): JwtClaims? {
        val validator = jwtValidator {
            TokenAlgorithm.entries.forEach { algorithm -> algorithms(algorithm.signature) }
            type = TokenSigner.ACCESS_TYPE
            issuer = rules.issuerOf(tenant)
            audiences.forEach { name -> audience(name) }
            require(Claims.SUBJECT, Claims.CLIENT)
        }
        val valid = jwt.validate(token = token, validator = validator, keys = keys.verifying).getOrNull()
        return valid?.claims
    }
}
