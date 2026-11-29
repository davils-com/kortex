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

package com.davils.kortex.authority

import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.authority.internal.state.Unrecorded
import com.davils.krypt.authority.CertificateAuthority
import com.davils.krypt.authority.IssuanceRequest
import com.davils.krypt.authority.profile.CertificateProfile
import com.davils.krypt.core.algorithm.KeyType
import com.davils.krypt.keystore.Identities
import com.davils.krypt.keystore.Identity
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.primitive.signature.Signer
import com.davils.krypt.spiffe.SpiffeId
import com.davils.krypt.x509.Certificate
import com.davils.krypt.x509.name.DistinguishedName
import kotlin.time.Duration

/**
 * Issues the own X.509-SVID of a member of the control plane with the key of the authority, before the store that
 * the plugin [Authority] keeps its state in exists, so that the member can speak mutual TLS with the others while
 * their store forms. Hand the certificate to [AuthorityBuilder.record], so that it is recorded once the authority
 * starts.
 *
 * @param crypto the primitives of krypt.
 * @param certificate the certificate of the authority.
 * @param signer the signer of its key.
 * @param subject the SPIFFE id of the member.
 * @param validity how long the certificate is valid, at most [AuthorityBuilder.MAX_VALIDITY].
 * @param keyType the type of the new key.
 * @return the key of the member and its certificate.
 * @throws IllegalArgumentException when [certificate] is no authority or [signer] does not hold its key.
 * @throws IllegalStateException when the authority refuses to issue, such as for a validity that is too long.
 * @since 1.0.0
 */
public suspend fun ownIdentity(
    crypto: Crypto,
    certificate: Certificate,
    signer: Signer,
    subject: SpiffeId,
    validity: Duration = AuthorityBuilder.DEFAULT_VALIDITY,
    keyType: KeyType = KeyType.P256,
): Identity {
    val authority = CertificateAuthority(
        crypto = crypto,
        certificate = certificate,
        signer = signer,
        repository = Unrecorded,
    )
    val pair = crypto.keys.generate(keyType)
    val request = IssuanceRequest(
        subject = DistinguishedName.Empty,
        publicKey = pair.publicKey,
        profile = CertificateProfile.SpiffeSvid,
        names = listOf(subject.toGeneralName()),
        validity = validity,
    )
    val issued = checkNotNull(authority.issue(request).getOrNull()) { "The authority refused the own identity" }
    val identity = Identities(crypto).of(pair.privateKey, listOf(issued))
    return checkNotNull(identity.getOrNull()) { "The key does not fit" }
}
