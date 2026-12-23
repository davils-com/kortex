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

package com.davils.kortex.network.enrollment.fixture

import com.davils.kore.core.outcome.getOrNull
import com.davils.kore.core.principal.currentPrincipal
import com.davils.kortex.fixture.pki.TestPki
import com.davils.kortex.network.api.authority.model.AuthorityBundle
import com.davils.kortex.network.api.authority.model.AuthorityEnrollmentRequest
import com.davils.kortex.network.api.authority.model.AuthorityError
import com.davils.kortex.network.api.authority.model.AuthorityErrorCode
import com.davils.kortex.network.api.authority.model.AuthorityIssued
import com.davils.kortex.network.api.authority.model.AuthorityRenewalRequest
import com.davils.kortex.network.api.authority.operation.AuthorityBundleResponse
import com.davils.kortex.network.api.authority.operation.AuthorityEnrollResponse
import com.davils.kortex.network.api.authority.operation.AuthorityRenewResponse
import com.davils.kortex.network.api.authority.operation.AuthorityRevocationsResponse
import com.davils.kortex.network.api.authority.server.AuthorityCertificatesService
import com.davils.kortex.network.api.authority.server.AuthorityEnrollmentService
import com.davils.kortex.network.api.authority.server.AuthorityTrustService
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.x509.Certificate
import com.davils.krypt.x509.request.CertificationRequests
import kotlinx.io.bytestring.ByteString
import kotlin.io.encoding.Base64

internal const val HANDED_OVER: String = "0011223344556677.handed"
internal const val SEQUENCE: Long = 7L

internal class IssuingDesk(private val pki: TestPki, private val service: String) :
    AuthorityEnrollmentService,
    AuthorityCertificatesService,
    AuthorityTrustService {
    override suspend fun enroll(body: AuthorityEnrollmentRequest): AuthorityEnrollResponse {
        val refusal = AuthorityEnrollResponse.Unauthorized(AuthorityError(code = AuthorityErrorCode.UNAVAILABLE))
        if (body.token != HANDED_OVER) return refusal
        return AuthorityEnrollResponse.Ok(issued(body.request))
    }

    override suspend fun renew(body: AuthorityRenewalRequest): AuthorityRenewResponse {
        val refusal = AuthorityRenewResponse.Forbidden(AuthorityError(code = AuthorityErrorCode.UNAVAILABLE))
        if (currentPrincipal()?.id != pki.idOf(service).text) return refusal
        return AuthorityRenewResponse.Ok(issued(body.request))
    }

    override suspend fun bundle(): AuthorityBundleResponse = AuthorityBundleResponse.Ok(
        AuthorityBundle(authorities = listOf(textOf(pki.certificate)), sequence = SEQUENCE),
    )

    override suspend fun revocations(): AuthorityRevocationsResponse = AuthorityRevocationsResponse.NotFound(
        AuthorityError(code = AuthorityErrorCode.UNPUBLISHED),
    )

    private suspend fun issued(text: String): AuthorityIssued {
        val decoded = CertificationRequests(Crypto()).decode(ByteString(Base64.decode(text)))
        val request = checkNotNull(decoded.getOrNull()) { "The request cannot be read" }
        val publicKey = checkNotNull(request.publicKey) { "The key of the request cannot be read" }
        val certificate = pki.certificateOf(service, publicKey)
        return AuthorityIssued(
            certificates = listOf(textOf(certificate)),
            authorities = listOf(textOf(pki.certificate)),
            sequence = SEQUENCE,
        )
    }

    private fun textOf(certificate: Certificate): String = Base64.encode(certificate.encoded.toByteArray())
}
