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

package com.davils.kortex.example.controlplane

import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.core.configuration.IdentityMaterial
import com.davils.kortex.core.launch.Settings
import com.davils.krypt.core.algorithm.SignatureAlgorithm
import com.davils.krypt.keystore.Identity
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.primitive.key.PublicKey
import com.davils.krypt.primitive.signature.Signer
import kotlinx.io.bytestring.ByteString

internal const val AUTHORITY_CERTIFICATE: String = "ca.pem"
internal const val AUTHORITY_KEY: String = "ca-key.pem"

internal class SigningKey(private val identity: Identity, private val crypto: Crypto) : Signer {
    override val publicKey: PublicKey =
        checkNotNull(identity.certificate.publicKey) { "The certificate of the authority names no usable key" }

    override val algorithm: SignatureAlgorithm = with(identity.privateKey) {
        crypto.signatures.defaultFor(family = family, curve = curve, bits = bits)
    }

    override suspend fun sign(data: ByteString): ByteString =
        crypto.signatures.sign(key = identity.privateKey, data = data, algorithm = algorithm)

    override fun toString(): String = "SigningKey($algorithm)"

    companion object {
        suspend fun of(settings: Settings): SigningKey {
            val material = IdentityMaterial(certificates = AUTHORITY_CERTIFICATE, key = AUTHORITY_KEY)
            val identity = settings.materials.identity(material)
            val found = checkNotNull(identity.getOrNull()) { "The key of the authority cannot be read: $identity" }
            return SigningKey(identity = found, crypto = settings.materials.crypto)
        }
    }
}
