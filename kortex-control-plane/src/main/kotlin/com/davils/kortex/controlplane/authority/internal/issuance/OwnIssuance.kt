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

package com.davils.kortex.controlplane.authority.internal.issuance

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.getOrNull
import com.davils.krypt.authority.CertificateAuthority
import com.davils.krypt.authority.IssuanceFailure
import com.davils.krypt.authority.IssuanceRequest
import com.davils.krypt.authority.profile.CertificateProfile
import com.davils.krypt.core.algorithm.KeyType
import com.davils.krypt.keystore.Identities
import com.davils.krypt.keystore.Identity
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.spiffe.SpiffeId
import com.davils.krypt.x509.Certificate
import com.davils.krypt.x509.name.DistinguishedName
import kotlin.time.Duration

internal class OwnIssuance(
    private val crypto: Crypto,
    private val subject: SpiffeId,
    private val validity: Duration,
    private val keyType: KeyType = KeyType.P256,
    private val chain: List<Certificate> = emptyList(),
) {
    suspend fun issue(authority: CertificateAuthority): Outcome<Identity, IssuanceFailure> {
        val pair = crypto.keys.generate(keyType)
        val request = IssuanceRequest(
            subject = DistinguishedName.Empty,
            publicKey = pair.publicKey,
            profile = CertificateProfile.SpiffeSvid,
            names = listOf(subject.toGeneralName()),
            validity = authority.within(validity),
        )
        return when (val issued = authority.issue(request)) {
            is Outcome.Success -> {
                val identity = Identities(crypto).of(pair.privateKey, listOf(issued.value) + chain)
                Outcome.Success(checkNotNull(identity.getOrNull()) { "The key does not fit" })
            }

            is Outcome.Failure -> {
                issued
            }
        }
    }
}
