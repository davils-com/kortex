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
import com.davils.kortex.controlplane.authority.AuthorityFailure
import com.davils.kortex.controlplane.authority.IssuingAuthority
import com.davils.kortex.network.api.authority.model.AuthorityEnrollmentRequest
import com.davils.kortex.network.api.authority.model.AuthorityError
import com.davils.kortex.network.api.authority.operation.AuthorityEnrollResponse
import com.davils.kortex.network.api.authority.server.AuthorityEnrollmentService

internal class EnrollmentApi(private val authority: suspend () -> IssuingAuthority) : AuthorityEnrollmentService {
    override suspend fun enroll(body: AuthorityEnrollmentRequest): AuthorityEnrollResponse {
        val issuing = authority()
        val request = derOf(
            body.request,
        ) ?: return AuthorityEnrollResponse.BadRequest(errorOf(AuthorityFailure.InvalidRequest))
        return when (val issued = issuing.enrolled(token = body.token, request = request)) {
            is Outcome.Success -> {
                AuthorityEnrollResponse.Ok(
                    issuedOf(certificates = issued.value, issuing = issuing),
                )
            }

            is Outcome.Failure -> {
                refusalOf(issued.failure)
            }
        }
    }

    private fun refusalOf(failure: AuthorityFailure): AuthorityEnrollResponse = refusals.getValue(
        failure,
    )(errorOf(failure))

    private companion object {
        private val refusals: Map<AuthorityFailure, (AuthorityError) -> AuthorityEnrollResponse> = mapOf(
            AuthorityFailure.InvalidToken to AuthorityEnrollResponse::Unauthorized,
            AuthorityFailure.InvalidRequest to AuthorityEnrollResponse::BadRequest,
            AuthorityFailure.Denied to AuthorityEnrollResponse::BadRequest,
            AuthorityFailure.InvalidTtl to AuthorityEnrollResponse::BadRequest,
            AuthorityFailure.NotRevocable to AuthorityEnrollResponse::BadRequest,
            AuthorityFailure.Unavailable to AuthorityEnrollResponse::ServiceUnavailable,
        )
    }
}
