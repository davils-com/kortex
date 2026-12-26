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

package com.davils.kortex.example.operator

import com.davils.katalog.files.DiskDirectory
import com.davils.katalog.files.write
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.primitive.key.PrivateKey
import com.davils.krypt.x509.Certificate
import com.davils.krypt.x509.Certificates

internal class Material(crypto: Crypto, private val root: DiskDirectory) {
    private val certificates: Certificates = Certificates(crypto)
    private val keys = crypto.keys

    suspend fun certificate(path: String, certificate: Certificate) {
        text(path, certificates.encodePem(certificate))
    }

    suspend fun key(path: String, key: PrivateKey) {
        text(path, keys.encodePem(key))
    }

    suspend fun text(path: String, text: String) {
        root.file(path).write(text) {
            createParents()
            ownerOnly()
        }
    }

    suspend fun issued(directory: String, name: String, issued: Issued) {
        certificate("$directory/$name.pem", issued.certificate)
        key("$directory/$name-key.pem", issued.key)
    }

    override fun toString(): String = "Material($root)"
}
