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
import com.davils.kore.core.principal.currentPrincipal
import com.davils.kortex.controlplane.authority.AuthorityFailure
import com.davils.kortex.controlplane.authority.IssuingAuthority
import com.davils.kortex.controlplane.authority.JoinToken
import com.davils.kortex.network.api.authority.model.AuthorityError
import com.davils.kortex.network.api.authority.model.AuthorityJoinToken
import com.davils.kortex.network.api.authority.model.AuthorityJoinTokenRequest
import com.davils.kortex.network.api.authority.operation.AuthorityCreateJoinTokenResponse
import com.davils.kortex.network.api.authority.server.AuthorityTokensService
import kotlin.time.Duration.Companion.seconds

internal class TokensApi(private val authority: suspend () -> IssuingAuthority) : AuthorityTokensService {
    override suspend fun createJoinToken(body: AuthorityJoinTokenRequest): AuthorityCreateJoinTokenResponse {
        val issuing = authority()
        val settings = issuing.configuration
        val isAdmin = currentPrincipal()?.id in settings.admins
        val denied = Outcome.Failure(AuthorityFailure.Denied).takeUnless { isAdmin }
        val ttl = body.ttlSeconds?.seconds ?: settings.tokenTtl
        return when (val created = denied ?: issuing.token(service = body.service, ttl = ttl)) {
            is Outcome.Success -> AuthorityCreateJoinTokenResponse.Ok(handedOut(created.value))
            is Outcome.Failure -> refusalOf(created.failure)
        }
    }

    private fun handedOut(token: JoinToken): AuthorityJoinToken = try {
        AuthorityJoinToken(
            id = token.id,
            subject = token.subject.text,
            token = token.text.reveal { chars -> chars.concatToString() },
        )
    } finally {
        token.text.destroy()
    }

    private fun refusalOf(failure: AuthorityFailure): AuthorityCreateJoinTokenResponse {
        val make = refusals[failure] ?: AuthorityCreateJoinTokenResponse::BadRequest
        return make(errorOf(failure))
    }

    private companion object {
        private val refusals: Map<AuthorityFailure, (AuthorityError) -> AuthorityCreateJoinTokenResponse> = mapOf(
            AuthorityFailure.Denied to AuthorityCreateJoinTokenResponse::Forbidden,
            AuthorityFailure.Unavailable to AuthorityCreateJoinTokenResponse::ServiceUnavailable,
        )
    }
}
