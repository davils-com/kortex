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

package com.davils.kortex.addon.authservice.internal.key

import com.davils.kortex.addon.authservice.TokenAlgorithm
import com.davils.krypt.jose.JoseKey
import com.davils.krypt.jose.jwk.JsonWebKeys
import com.davils.krypt.jose.jwk.Jwk
import com.davils.krypt.jose.jwk.JwkSet
import com.davils.krypt.jose.jwk.KeyUse
import com.davils.krypt.keyset.Keyset
import com.davils.krypt.keyset.KeysetKey
import kotlin.time.Duration
import kotlin.time.Instant

internal class KeyChain(private val keyset: Keyset, private val lead: Duration) {
    val keys: List<KeysetKey> = keyset.keys.filter(KeysetKey::isUsable).sortedBy(KeysetKey::createdAt)

    val verifying: List<JoseKey> = keys.mapNotNull { key ->
        key.publicKey?.let { public -> JoseKey.Public(key = public, keyId = key.id.hex) }
    }

    fun signerAt(at: Instant): SigningKey {
        val key = currentAt(at)
        val private = checkNotNull(key.privateKey) { "The key set of a tenant holds private keys" }
        val named = JoseKey.Private(key = private, keyId = key.id.hex)
        return SigningKey(named, algorithmOf(key).signature)
    }

    fun currentAt(at: Instant): KeysetKey = keys.lastOrNull { key -> key.createdAt + lead <= at } ?: keys.first()

    fun published(webKeys: JsonWebKeys): JwkSet = JwkSet(keys.mapNotNull { key -> publishedOf(webKeys, key) })

    private fun publishedOf(webKeys: JsonWebKeys, key: KeysetKey): Jwk? {
        val public = key.publicKey ?: return null
        val algorithm = algorithmOf(key).signature
        return webKeys.of(
            key = public,
            keyId = key.id.hex,
            use = KeyUse.Signature,
            algorithm = algorithm.algorithmName,
        )
    }

    private fun algorithmOf(key: KeysetKey): TokenAlgorithm =
        TokenAlgorithm.entries.first { algorithm -> algorithm.type == keyset.purposeOf(key).keyType }

    override fun toString(): String = "KeyChain(${keys.size})"
}
