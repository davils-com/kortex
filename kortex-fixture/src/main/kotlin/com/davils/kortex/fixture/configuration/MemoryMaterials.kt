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

package com.davils.kortex.fixture.configuration

import com.davils.kortex.core.configuration.Materials
import com.davils.krypt.keystore.Identity
import com.davils.krypt.keystore.material.MaterialRead
import com.davils.krypt.keystore.material.MaterialRef
import com.davils.krypt.keystore.material.MaterialSource
import com.davils.krypt.keystore.material.MaterialWriter
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.x509.Certificate
import com.davils.krypt.x509.Certificates
import com.davils.krypt.x509.path.TrustAnchor
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.encodeToByteString

public class MemoryMaterials(private val crypto: Crypto = Crypto()) : MaterialSource {
    private val stored: MutableMap<String, ByteString> = mutableMapOf()

    override suspend fun read(ref: MaterialRef, maximumBytes: Int): MaterialRead {
        val bytes = stored[ref.name] ?: return MaterialRead.Missing
        return MaterialRead.Found(bytes)
    }

    public fun materials(): Materials = Materials(crypto = crypto, source = this)

    public fun remove(name: String) {
        stored -= name
    }

    public fun secret(name: String, text: String) {
        stored[name] = text.encodeToByteString()
    }

    public suspend fun identity(certificates: String, key: String, identity: Identity) {
        val writer = MaterialWriter(crypto) { ref, bytes, _ -> stored[ref.name] = bytes }
        writer.writePem(certificates = MaterialRef(certificates), key = MaterialRef(key), identity = identity)
    }

    public fun anchor(name: String, anchor: TrustAnchor) {
        certificate(name = name, certificate = checkNotNull(anchor.certificate) { "The anchor has no certificate" })
    }

    public fun certificate(name: String, certificate: Certificate) {
        val text = Certificates(crypto).encodePem(certificate)
        stored[name] = text.encodeToByteString()
    }
}
