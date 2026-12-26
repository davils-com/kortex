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

package com.davils.kortex.addon.authservice

import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.getOrNull
import com.davils.krypt.core.algorithm.KeyType
import com.davils.krypt.jose.JoseKey
import com.davils.krypt.jose.jwk.JsonWebKeys
import com.davils.krypt.jose.jwk.JwkSet
import com.davils.krypt.jose.jwk.KeyUse
import com.davils.krypt.jose.jws.JwsAlgorithm
import com.davils.krypt.jose.jwt.Jwt
import com.davils.krypt.jose.jwt.jwtClaims
import com.davils.krypt.jose.jwt.jwtValidator
import com.davils.krypt.keyset.KeyPurpose
import com.davils.krypt.keyset.Keyset
import com.davils.krypt.keyset.Keysets
import com.davils.krypt.primitive.Crypto
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes

private const val SUBJECT: String = "0190d6f0-0000-7000-8000-000000000001"
private const val TYPE: String = "at+jwt"

private val crypto = Crypto()
private val jwt = Jwt(crypto)
private val webKeys = JsonWebKeys(crypto)

private val validator = jwtValidator {
    algorithms(JwsAlgorithm.ES384)
    type = TYPE
}

private suspend fun signed(keyset: Keyset): String {
    val primary = keyset.primary
    val key = JoseKey.Private(key = primary.privateKey.shouldNotBeNull(), keyId = primary.id.hex)
    val claims = jwtClaims {
        tokenSubject = SUBJECT
        expiresAt = Clock.System.now() + 5.minutes
    }
    return jwt.sign(claims = claims, key = key, algorithm = JwsAlgorithm.ES384, type = TYPE)
}

private suspend fun published(keyset: Keyset): List<JoseKey> {
    val public = keyset.keys.mapNotNull { key ->
        key.publicKey?.let { found ->
            val algorithm = JwsAlgorithm.ES384.algorithmName
            webKeys.of(key = found, keyId = key.id.hex, use = KeyUse.Signature, algorithm = algorithm)
        }
    }
    val decoded = webKeys.decodeSet(JwkSet(public).encode()).getOrNull()
    val received = decoded.shouldNotBeNull()
    return received.keys.mapNotNull { key -> webKeys.key(key).getOrNull() }
}

class SigningKeysTest : FunSpec({
    context("the keys of a key set") {
        test("sign tokens that verify with the published set before and after a rotation") {
            val keysets = Keysets(crypto)
            val first = keysets.generate(KeyPurpose.Signing(KeyType.P384))
            val before = signed(first)
            val rotated = keysets.rotate(first)
            val after = signed(rotated)
            listOf(before, after).forEach { token ->
                val validated = jwt.validate(token = token, validator = validator, keys = published(rotated))
                val claims = validated.getOrNull().shouldNotBeNull().claims
                claims.subject shouldBe SUBJECT
            }
            jwt.validate(token = after, validator = validator, keys = published(first)).failureOrNull() shouldNotBe null
        }
    }
})
