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

package com.davils.kortex.controlplane.authority

import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.controlplane.authority.internal.issuance.OwnContexts
import com.davils.kortex.controlplane.authority.internal.issuance.OwnIssuance
import com.davils.kortex.controlplane.authority.internal.state.Unrecorded
import com.davils.krypt.authority.CertificateAuthority
import com.davils.krypt.spiffe.TrustDomain

private const val SERVICE: String = "service"

/**
 * Issues the own certificate of a member of the control plane with the key of the authority and builds the TLS
 * contexts of its listeners and clients, before the addon [Authority] runs. Hand the result to [AuthorityBuilder.own]
 * of the same service, which keeps the certificate renewed.
 *
 * ```kotlin
 * val own = ownCredentials(service = "authority") {
 *     issuing.applyTo(this)
 *     signer = hsm
 * }
 * ```
 *
 * @param service the name of the service, the last segment of its SPIFFE id.
 * @param peers the other trust domains whose services may call and be called, such as those of the cells of a
 *   federation; they must be issued below the same anchors. None by default.
 * @param describe describes the authority exactly as for [Authority].
 * @return the credentials, valid for [AuthorityBuilder.validity] from now on until they are renewed.
 * @throws com.davils.kore.core.validation.report.ValidationException when the description is not valid.
 * @throws IllegalArgumentException when [service] is no segment of a SPIFFE id or a peer is no trust domain.
 * @throws IllegalStateException when the authority refuses to issue.
 * @since 1.0.0
 */
public suspend fun ownCredentials(
    service: String,
    peers: Set<String> = emptySet(),
    describe: AuthorityBuilder.() -> Unit,
): OwnCredentials {
    val builder = AuthorityBuilder()
    builder.describe()
    val configuration = builder.build()
    val material = configuration.material()
    val subject = material.trustDomain.idOf(SERVICE, service)
    val authority = CertificateAuthority(
        crypto = material.crypto,
        certificate = material.certificate,
        signer = material.signer,
        repository = Unrecorded,
    )
    val issuance = OwnIssuance(
        crypto = material.crypto,
        subject = subject,
        validity = configuration.validity,
        chain = configuration.chain,
    )
    val identity = checkNotNull(issuance.issue(authority).getOrNull()) { "The authority refused the own identity" }
    val contexts = OwnContexts(
        crypto = material.crypto,
        anchors = configuration.anchors,
        trustDomains = listOf(material.trustDomain) + peers.map(TrustDomain::of),
        identity = identity,
    )
    return OwnCredentials(subject = subject, issuance = issuance, contexts = contexts, identity = identity)
}
