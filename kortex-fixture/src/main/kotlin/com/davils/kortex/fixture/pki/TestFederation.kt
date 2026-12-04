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

package com.davils.kortex.fixture.pki

import com.davils.kore.core.outcome.getOrNull
import com.davils.krypt.authority.CertificateAuthority
import com.davils.krypt.authority.IssuanceRequest
import com.davils.krypt.authority.profile.CertificateProfile
import com.davils.krypt.core.algorithm.KeyType
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.spiffe.TrustDomain
import com.davils.krypt.x509.Certificate
import com.davils.krypt.x509.extension.NameConstraints
import com.davils.krypt.x509.name.GeneralName
import com.davils.krypt.x509.name.distinguishedName
import kotlin.time.Duration.Companion.days

public class TestFederation private constructor(
    public val crypto: Crypto,
    private val root: CertificateAuthority,
) {
    public val certificate: Certificate get() = root.certificate

    public suspend fun cell(trustDomain: String): TestPki =
        cell(trustDomain = trustDomain, permitted = listOf(GeneralName.Uri(trustDomain)), pathLength = 0)

    public suspend fun cell(trustDomain: String, permitted: List<GeneralName>, pathLength: Int?): TestPki {
        val pair = crypto.keys.generate(KeyType.P256)
        val request = IssuanceRequest(
            subject = distinguishedName { commonName(trustDomain) },
            publicKey = pair.publicKey,
            profile = CertificateProfile.intermediate(pathLength),
            validity = CELL_DAYS.days,
            nameConstraints = NameConstraints(permitted = permitted),
        )
        val intermediate = checkNotNull(root.issue(request).getOrNull()) { "The root refused the intermediate" }
        val authority = CertificateAuthority(
            crypto = crypto,
            certificate = intermediate,
            signer = crypto.signatures.signer(pair.privateKey),
            repository = MemoryRepository(),
        )
        return TestPki(authority = authority, crypto = crypto, trustDomain = TrustDomain.of(trustDomain))
    }

    public companion object {
        private const val ROOT: String = "kortex-test-federation"
        private const val ROOT_DAYS: Int = 60
        private const val CELL_DAYS: Int = 30

        public suspend fun create(): TestFederation {
            val crypto = Crypto()
            val pair = crypto.keys.generate(KeyType.P256)
            val signer = crypto.signatures.signer(pair.privateKey)
            val certificate = CertificateAuthority.createRoot(
                crypto = crypto,
                signer = signer,
                subject = distinguishedName { commonName(ROOT) },
                validity = ROOT_DAYS.days,
            )
            val root = CertificateAuthority(
                crypto = crypto,
                certificate = certificate,
                signer = signer,
                repository = MemoryRepository(),
            )
            return TestFederation(crypto = crypto, root = root)
        }
    }
}
