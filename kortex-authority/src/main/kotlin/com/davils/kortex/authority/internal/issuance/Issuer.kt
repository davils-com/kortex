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

package com.davils.kortex.authority.internal.issuance

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.authority.AuthorityFailure
import com.davils.krypt.authority.CertificateAuthority
import com.davils.krypt.authority.IssuanceFailure
import com.davils.krypt.authority.IssuanceRequest
import com.davils.krypt.authority.profile.CertificateProfile
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.spiffe.SpiffeId
import com.davils.krypt.x509.Certificate
import com.davils.krypt.x509.name.DistinguishedName
import com.davils.krypt.x509.request.CertificationRequest
import com.davils.krypt.x509.request.CertificationRequests
import kotlinx.io.bytestring.ByteString
import kotlin.time.Duration

internal class Issuer(
    crypto: Crypto,
    private val authority: CertificateAuthority,
    private val chain: List<Certificate>,
    private val validity: Duration,
) {
    private val requests: CertificationRequests = CertificationRequests(crypto)

    fun requestOf(der: ByteString): CertificationRequest? = requests.decode(der).getOrNull()

    suspend fun isProven(request: CertificationRequest): Boolean =
        request.publicKey != null && requests.verify(request).isValid

    suspend fun issue(request: CertificationRequest, subject: SpiffeId): Outcome<List<Certificate>, AuthorityFailure> {
        val key = request.publicKey?.takeIf {
            isProven(
                request,
            )
        } ?: return Outcome.Failure(AuthorityFailure.InvalidRequest)
        val issuance = IssuanceRequest(
            subject = DistinguishedName.Empty,
            publicKey = key,
            profile = CertificateProfile.SpiffeSvid,
            names = listOf(subject.toGeneralName()),
            validity = validity,
        )
        return when (val issued = authority.issue(issuance)) {
            is Outcome.Success -> Outcome.Success(listOf(issued.value) + chain)
            is Outcome.Failure -> Outcome.Failure(failureOf(issued.failure))
        }
    }

    private fun failureOf(failure: IssuanceFailure): AuthorityFailure =
        AuthorityFailure.Unavailable.takeIf { failure in unavailable } ?: AuthorityFailure.InvalidRequest

    private companion object {
        private val unavailable: Set<IssuanceFailure> = setOf(
            IssuanceFailure.SerialConflict,
            IssuanceFailure.RepositoryUnavailable,
        )
    }
}
