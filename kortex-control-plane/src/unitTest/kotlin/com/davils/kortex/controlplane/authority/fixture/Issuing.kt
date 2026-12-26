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

import com.davils.kortex.controlplane.authority.AuthorityBuilder
import com.davils.kortex.controlplane.authority.IssuingAuthority
import com.davils.kortex.controlplane.authority.internal.issuance.Issuer
import com.davils.kortex.controlplane.authority.internal.issuance.Presented
import com.davils.kortex.controlplane.authority.internal.state.EtcdRepository
import com.davils.kortex.controlplane.authority.internal.state.IssuedQuota
import com.davils.kortex.controlplane.authority.internal.state.JournaledRepository
import com.davils.kortex.controlplane.authority.internal.state.Tokens
import com.davils.krypt.authority.CertificateAuthority
import com.davils.krypt.authority.store.AuthorityRepository
import com.davils.krypt.core.algorithm.KeyType
import com.davils.krypt.primitive.signature.Signer
import com.davils.krypt.spiffe.TrustDomain
import com.davils.krypt.x509.request.CertificationRequest
import com.davils.krypt.x509.request.CertificationRequests
import com.davils.kvant.core.EtcdClient
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes

private val brief: Duration = 200.milliseconds

internal suspend fun Root.request(): CertificationRequest {
    val pair = crypto.keys.generate(KeyType.P256)
    return CertificationRequests(crypto).create(crypto.signatures.signer(pair.privateKey)) { }
}

internal fun Root.authorityWith(repository: AuthorityRepository, signer: Signer = this.signer): CertificateAuthority =
    CertificateAuthority(crypto = crypto, certificate = certificate, signer = signer, repository = repository)

internal fun Root.issuerWith(
    authority: CertificateAuthority,
    validity: Duration = 1.minutes,
    limit: Duration = brief,
    signed: (Boolean) -> Unit = {},
): Issuer = Issuer(
    crypto = crypto,
    authority = authority,
    chain = emptyList(),
    validity = validity,
    limit = limit,
    signed = signed,
)

internal fun Root.issuing(
    client: EtcdClient,
    signer: Signer = this.signer,
    limit: Duration = brief,
): IssuingAuthority {
    val builder = AuthorityBuilder()
    builder.crypto = crypto
    builder.certificate = certificate
    builder.signer = this.signer
    builder.trustDomain = TRUST_DOMAIN
    val store = EtcdRepository(client = client, crypto = crypto)
    val authority = authorityWith(JournaledRepository(inner = store, pause = brief), signer)
    return IssuingAuthority(
        configuration = builder.build(),
        trustDomain = TrustDomain.of(TRUST_DOMAIN),
        authority = authority,
        issuer = issuerWith(authority, limit = limit),
        tokens = Tokens(client = client, crypto = crypto, entropy = { System.nanoTime() }),
        presented = Presented(authority = authority, repository = store),
        quota = IssuedQuota(client = client, maxCertificates = AuthorityBuilder.DEFAULT_MAX_CERTIFICATES) { },
    )
}
