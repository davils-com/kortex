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

package com.davils.kortex.controlplane.authority.fixture

import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.fixture.pki.MemoryRepository
import com.davils.krypt.authority.CertificateAuthority
import com.davils.krypt.authority.IssuanceRequest
import com.davils.krypt.authority.profile.CertificateProfile
import com.davils.krypt.core.algorithm.KeyType
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.primitive.signature.Signer
import com.davils.krypt.x509.Certificate
import com.davils.krypt.x509.extension.NameConstraints
import com.davils.krypt.x509.name.GeneralName
import com.davils.krypt.x509.name.distinguishedName
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days

internal const val TRUST_DOMAIN: String = "kortex.test"
internal const val ORDERS: String = "orders"
internal const val SERVICE: String = "service"

private const val ROOT_DAYS: Int = 30
private const val INTERMEDIATE_DAYS: Int = ROOT_DAYS - 1

internal class Root(val crypto: Crypto, val certificate: Certificate, val signer: Signer)

internal suspend fun rootOf(name: String = "kortex-unit-authority", crypto: Crypto = Crypto()): Root {
    val pair = crypto.keys.generate(KeyType.P256)
    val signer = crypto.signatures.signer(pair.privateKey)
    val certificate = CertificateAuthority.createRoot(
        crypto = crypto,
        signer = signer,
        subject = distinguishedName { commonName(name) },
        validity = ROOT_DAYS.days,
    )
    return Root(crypto = crypto, certificate = certificate, signer = signer)
}

internal suspend fun Root.intermediateOf(
    trustDomain: String = TRUST_DOMAIN,
    permitted: List<GeneralName> = listOf(GeneralName.Uri(trustDomain)),
    excluded: List<GeneralName> = emptyList(),
    pathLength: Int? = 0,
    validity: Duration = INTERMEDIATE_DAYS.days,
): Root {
    val pair = crypto.keys.generate(KeyType.P256)
    val request = IssuanceRequest(
        subject = distinguishedName { commonName(trustDomain) },
        publicKey = pair.publicKey,
        profile = CertificateProfile.intermediate(pathLength),
        validity = validity,
        nameConstraints = NameConstraints(permitted = permitted, excluded = excluded),
    )
    val root = CertificateAuthority(
        crypto = crypto,
        certificate = certificate,
        signer = signer,
        repository = MemoryRepository(),
    )
    val issued = checkNotNull(root.issue(request).getOrNull()) { "The root refused the intermediate" }
    return Root(crypto = crypto, certificate = issued, signer = crypto.signatures.signer(pair.privateKey))
}
