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

package com.davils.kortex.controlplane.authority.internal

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.controlplane.authority.AuthorityConfiguration
import com.davils.kortex.controlplane.authority.isCellAuthority
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.spiffe.TrustDomain
import com.davils.krypt.x509.Certificate
import com.davils.krypt.x509.path.PathValidation
import com.davils.krypt.x509.path.PathValidator
import com.davils.krypt.x509.path.TrustAnchor
import com.davils.krypt.x509.path.ValidationParameters

@OptIn(DavilsInternal::class)
internal fun isFederatedBy(certificate: Certificate, root: Certificate, trustDomain: TrustDomain?): Boolean {
    val isIssued = certificate.issuer == root.subject
    val domain = trustDomain?.name.orEmpty()
    return isIssued && isCellAuthority(certificate = certificate, trustDomain = domain)
}

internal suspend fun isRootedIn(
    crypto: Crypto,
    certificate: Certificate,
    roots: List<Certificate>,
    intermediates: List<Certificate> = emptyList(),
): Boolean {
    val validator = PathValidator(crypto = crypto, anchors = roots.map(TrustAnchor::of))
    val parameters = ValidationParameters(isRevocationRequired = false)
    val path = validator.validate(leaf = certificate, intermediates = intermediates, parameters = parameters)
    return path is PathValidation.Valid
}

internal suspend fun isAnchored(material: Material, configuration: AuthorityConfiguration): Boolean {
    val certificate = material.certificate
    val isAnchor = configuration.anchors.any { anchor -> anchor.encoded == certificate.encoded }
    return isAnchor ||
        isRootedIn(
            crypto = material.crypto,
            certificate = certificate,
            roots = configuration.anchors,
            intermediates = configuration.intermediates,
        )
}
