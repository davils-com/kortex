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

import com.davils.kore.core.outcome.getOrNull
import com.davils.krypt.authority.CertificateAuthority
import com.davils.krypt.authority.IssuanceRequest
import com.davils.krypt.authority.profile.CertificateProfile
import com.davils.krypt.core.algorithm.KeyType
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.primitive.key.PrivateKey
import com.davils.krypt.x509.Certificate
import com.davils.krypt.x509.name.GeneralName
import com.davils.krypt.x509.name.distinguishedName
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days

private val rootValidity: Duration = 365.days
private val leafValidity: Duration = 90.days

internal class Root private constructor(
    private val crypto: Crypto,
    private val authority: CertificateAuthority,
    val key: PrivateKey,
) {
    val certificate: Certificate get() = authority.certificate

    suspend fun issue(name: String, profile: CertificateProfile, hosts: List<GeneralName>): Issued {
        val pair = crypto.keys.generate(KeyType.P256)
        val request = IssuanceRequest(
            subject = distinguishedName { commonName(name) },
            publicKey = pair.publicKey,
            profile = profile,
            names = hosts,
            validity = leafValidity,
        )
        val issued = authority.issue(request)
        val certificate = checkNotNull(issued.getOrNull()) { "The certificate of $name was refused: $issued" }
        return Issued(certificate = certificate, key = pair.privateKey)
    }

    override fun toString(): String = "Root(${certificate.subject})"

    companion object {
        suspend fun create(crypto: Crypto, name: String): Root {
            val pair = crypto.keys.generate(KeyType.P256)
            val signer = crypto.signatures.signer(pair.privateKey)
            val certificate = CertificateAuthority.createRoot(
                crypto = crypto,
                signer = signer,
                subject = distinguishedName { commonName(name) },
                validity = rootValidity,
                pathLength = 0,
            )
            val authority = CertificateAuthority(
                crypto = crypto,
                certificate = certificate,
                signer = signer,
                repository = Forgetful,
            )
            return Root(crypto = crypto, authority = authority, key = pair.privateKey)
        }
    }
}
