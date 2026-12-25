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

@file:OptIn(DavilsInternal::class)

package com.davils.kortex.controlplane.authority

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.controlplane.authority.internal.issuance.OwnIssuance
import com.davils.kortex.controlplane.authority.internal.state.Unrecorded
import com.davils.kortex.network.enrollment.MeshKeyTypes
import com.davils.krypt.authority.CertificateAuthority
import com.davils.krypt.core.algorithm.KeyType
import com.davils.krypt.keystore.Identity
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.primitive.signature.Signer
import com.davils.krypt.spiffe.SpiffeId
import com.davils.krypt.x509.Certificate
import kotlin.time.Duration

/**
 * Issues the own X.509-SVID of a member of the control plane with the key of the authority, before the addon
 * [Authority] runs, so that the member can speak mutual TLS before the authority took its first write in etcd. Hand
 * the certificate to [AuthorityBuilder.record], so that it is recorded once the authority starts.
 *
 * Nobody renews this certificate: a service that runs longer than [validity] takes [ownCredentials] instead.
 *
 * @param crypto the primitives of krypt.
 * @param certificate the certificate of the authority.
 * @param signer the signer of its key.
 * @param subject the SPIFFE id of the member.
 * @param validity how long the certificate is valid, at most [AuthorityBuilder.MAX_VALIDITY] and no longer than
 *   [certificate].
 * @param keyType the type of the new key, one TLS has a signature scheme for: P-256, P-384, P-521, Ed25519, Ed448 or
 *   RSA from 3072 bits on.
 * @param chain the authorities between the new certificate and the anchors of the mesh, [certificate] first; empty when
 *   [certificate] is an anchor itself. Without them, a peer that trusts only the root refuses the certificate.
 * @return the key of the member with its certificate, followed by [chain].
 * @throws IllegalArgumentException when [certificate] is no authority, [signer] does not hold its key or [keyType] is
 *   another one.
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
    chain: List<Certificate> = emptyList(),
): Identity {
    require(keyType in MeshKeyTypes.allowed) { "The type of the key ${MeshKeyTypes.message}" }
    val authority = CertificateAuthority(
        crypto = crypto,
        certificate = certificate,
        signer = signer,
        repository = Unrecorded,
    )
    val issuance = OwnIssuance(
        crypto = crypto,
        subject = subject,
        validity = validity,
        keyType = keyType,
        chain = chain,
    )
    return checkNotNull(issuance.issue(authority).getOrNull()) { "The authority refused the own identity" }
}
