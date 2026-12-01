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

package com.davils.kortex.configuration.fixture

import com.davils.kortex.configuration.Materials
import com.davils.kortex.fixture.pki.TestPki
import com.davils.krypt.keystore.material.MaterialRead
import com.davils.krypt.keystore.material.MaterialRef
import com.davils.krypt.keystore.material.MaterialSource
import com.davils.krypt.keystore.material.MaterialWriter
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.x509.Certificates
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.encodeToByteString

internal const val CERTIFICATES: String = "gateway/client.pem"
internal const val KEY: String = "gateway/client.key"
internal const val ANCHOR: String = "gateway/ca.pem"

internal class MemoryMaterials(private val crypto: Crypto) : MaterialSource {
    private val stored: MutableMap<String, ByteString> = mutableMapOf()

    override suspend fun read(ref: MaterialRef, maximumBytes: Int): MaterialRead {
        val bytes = stored[ref.name] ?: return MaterialRead.Missing
        return MaterialRead.Found(bytes)
    }

    fun remove(name: String) {
        stored -= name
    }

    fun materials(): Materials = Materials(crypto = crypto, source = this)

    suspend fun store(pki: TestPki) {
        val identity = pki.server(TestPki.HOST)
        val writer = MaterialWriter(crypto) { ref, bytes, _ -> stored[ref.name] = bytes }
        writer.writePem(certificates = MaterialRef(CERTIFICATES), key = MaterialRef(KEY), identity = identity)
        val root = checkNotNull(pki.anchor.certificate) { "The test authority has no certificate" }
        val anchor = Certificates(crypto).encodePem(root)
        stored[ANCHOR] = anchor.encodeToByteString()
    }
}
