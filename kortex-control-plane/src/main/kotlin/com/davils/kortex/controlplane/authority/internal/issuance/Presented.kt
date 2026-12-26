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

import com.davils.kore.core.failure.attempted
import com.davils.krypt.authority.CertificateAuthority
import com.davils.krypt.authority.store.AuthorityRepository
import com.davils.krypt.x509.Certificate
import com.davils.krypt.x509.Certificates

internal class Presented(private val authority: CertificateAuthority, private val repository: AuthorityRepository) {
    private val certificates: Certificates = Certificates(authority.crypto)

    suspend fun isIssuedHere(certificate: Certificate): Boolean {
        val issuing = authority.certificate
        val isNamed = !certificate.isCa && certificate.issuer == issuing.subject
        val key = issuing.publicKey?.takeIf { isNamed } ?: return false
        return certificates.verifySignature(certificate = certificate, issuerKey = key).isValid
    }

    suspend fun isRecorded(certificate: Certificate): Boolean = attempted { repository.record(certificate) }.isSuccess
}
