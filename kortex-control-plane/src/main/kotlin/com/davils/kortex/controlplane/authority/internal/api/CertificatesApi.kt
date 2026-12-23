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

package com.davils.kortex.controlplane.authority.internal.api

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.getOrNull
import com.davils.kore.core.principal.currentPrincipal
import com.davils.kortex.controlplane.authority.AuthorityFailure
import com.davils.kortex.controlplane.authority.IssuingAuthority
import com.davils.kortex.network.api.authority.model.AuthorityError
import com.davils.kortex.network.api.authority.model.AuthorityRenewalRequest
import com.davils.kortex.network.api.authority.operation.AuthorityRenewResponse
import com.davils.kortex.network.api.authority.server.AuthorityCertificatesService
import com.davils.krypt.spiffe.SpiffeId
import com.davils.krypt.x509.Certificate
import kotlinx.io.bytestring.ByteString

internal class CertificatesApi(private val authority: suspend () -> IssuingAuthority) : AuthorityCertificatesService {
    override suspend fun renew(body: AuthorityRenewalRequest): AuthorityRenewResponse {
        val issuing = authority()
        val principal = currentPrincipal()?.id
        val caller = principal?.let { id -> SpiffeId.parse(id).getOrNull() }
        val request = derOf(body.request)
        val issued = request?.let { der -> renewed(issuing = issuing, request = der, caller = caller) }
        return when (issued) {
            is Outcome.Success -> {
                AuthorityRenewResponse.Ok(
                    issuedOf(certificates = issued.value, issuing = issuing),
                )
            }

            is Outcome.Failure -> {
                refusalOf(issued.failure)
            }

            null -> {
                refusalOf(AuthorityFailure.Denied.takeIf { caller == null } ?: AuthorityFailure.InvalidRequest)
            }
        }
    }

    private suspend fun renewed(
        issuing: IssuingAuthority,
        request: ByteString,
        caller: SpiffeId?,
    ): Outcome<List<Certificate>, AuthorityFailure>? = caller?.let { subject ->
        issuing.renewed(
            request = request,
            subject = subject,
        )
    }

    private fun refusalOf(failure: AuthorityFailure): AuthorityRenewResponse = refusals.getValue(
        failure,
    )(errorOf(failure))

    private companion object {
        private val refusals: Map<AuthorityFailure, (AuthorityError) -> AuthorityRenewResponse> = mapOf(
            AuthorityFailure.Denied to AuthorityRenewResponse::Forbidden,
            AuthorityFailure.InvalidToken to AuthorityRenewResponse::Forbidden,
            AuthorityFailure.NotRevocable to AuthorityRenewResponse::Forbidden,
            AuthorityFailure.InvalidRequest to AuthorityRenewResponse::BadRequest,
            AuthorityFailure.InvalidTtl to AuthorityRenewResponse::BadRequest,
            AuthorityFailure.Unavailable to AuthorityRenewResponse::ServiceUnavailable,
        )
    }
}
