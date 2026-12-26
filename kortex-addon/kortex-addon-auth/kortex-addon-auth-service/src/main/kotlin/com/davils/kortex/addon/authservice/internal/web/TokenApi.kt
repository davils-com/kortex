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

package com.davils.kortex.addon.authservice.internal.web

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.flatMap
import com.davils.kore.core.outcome.map
import com.davils.kortex.addon.authservice.api.oauth.model.OAuthIntrospection
import com.davils.kortex.addon.authservice.api.oauth.model.OAuthTokenAnswer
import com.davils.kortex.addon.authservice.api.oauth.operation.OAuthDescribeSubjectResponse
import com.davils.kortex.addon.authservice.api.oauth.operation.OAuthIntrospectTokenResponse
import com.davils.kortex.addon.authservice.api.oauth.operation.OAuthIssueTokenResponse
import com.davils.kortex.addon.authservice.api.oauth.operation.OAuthRevokeTokenResponse
import com.davils.kortex.addon.authservice.api.oauth.server.OAuthTokenService
import com.davils.kortex.addon.authservice.internal.client.ClientProof
import com.davils.kortex.addon.authservice.internal.oauth.OAuthFault
import com.davils.kortex.addon.authservice.internal.oauth.Parameters
import com.davils.kortex.addon.authservice.internal.oauth.Scopes
import com.davils.kortex.addon.authservice.internal.token.Introspected
import com.davils.kortex.addon.authservice.internal.token.TokenAnswer

private const val CLIENT: String = "client_id"
private const val PROOF_FIELD: String = "client_secret"
private const val ASSERTION_TYPE: String = "client_assertion_type"
private const val ASSERTION: String = "client_assertion"
private const val TOKEN: String = "token"
private const val ACCESS: String = "urn:ietf:params:oauth:token-type:access_token"

internal class TokenApi : OAuthTokenService {
    private val issueTokenVerdicts: Verdicts<OAuthIssueTokenResponse> = Verdicts(
        missing = OAuthIssueTokenResponse::NotFound,
        unavailable = OAuthIssueTokenResponse::ServiceUnavailable,
        refused = OAuthIssueTokenResponse::BadRequest,
        unproven = OAuthIssueTokenResponse::Unauthorized,
    )

    private val introspectTokenVerdicts: Verdicts<OAuthIntrospectTokenResponse> = Verdicts(
        missing = OAuthIntrospectTokenResponse::NotFound,
        unavailable = OAuthIntrospectTokenResponse::ServiceUnavailable,
        refused = OAuthIntrospectTokenResponse::BadRequest,
        unproven = OAuthIntrospectTokenResponse::Unauthorized,
    )

    private val revokeTokenVerdicts: Verdicts<OAuthRevokeTokenResponse> = Verdicts(
        missing = OAuthRevokeTokenResponse::NotFound,
        unavailable = OAuthRevokeTokenResponse::ServiceUnavailable,
        refused = OAuthRevokeTokenResponse::BadRequest,
        unproven = OAuthRevokeTokenResponse::Unauthorized,
    )

    private val describeSubjectVerdicts: Verdicts<OAuthDescribeSubjectResponse> = Verdicts(
        missing = OAuthDescribeSubjectResponse::NotFound,
        unavailable = OAuthDescribeSubjectResponse::ServiceUnavailable,
    )

    override suspend fun issueToken(
        tenant: String,
        grantType: String,
        code: String?,
        redirectUri: String?,
        codeVerifier: String?,
        refreshToken: String?,
        scope: String?,
        subjectToken: String?,
        subjectTokenType: String?,
        requestedTokenType: String?,
        actorToken: String?,
        clientId: String?,
        clientSecret: String?,
        clientAssertionType: String?,
        clientAssertion: String?,
        audience: List<String>?,
        resource: List<String>?,
    ): OAuthIssueTokenResponse {
        val parameters = parametersOf(
            audiences = audience.orEmpty() + resource.orEmpty(),
            "grant_type" to grantType,
            "code" to code,
            "redirect_uri" to redirectUri,
            "code_verifier" to codeVerifier,
            "refresh_token" to refreshToken,
            "scope" to scope,
            "subject_token" to subjectToken,
            "subject_token_type" to subjectTokenType,
            "requested_token_type" to requestedTokenType,
            "actor_token" to actorToken,
            CLIENT to clientId,
            PROOF_FIELD to clientSecret,
            ASSERTION_TYPE to clientAssertionType,
            ASSERTION to clientAssertion,
        )
        return issueTokenVerdicts.answer { inquiry, desk ->
            val issued = proven(inquiry, parameters).flatMap { proof ->
                desk.tokens().flatMap { tokens -> tokens.issue(proof, parameters) }
            }
            issued.map { answer -> OAuthIssueTokenResponse.Ok(answerOf(answer)) }
        }
    }

    override suspend fun introspectToken(
        tenant: String,
        token: String,
        tokenTypeHint: String?,
        clientId: String?,
        clientSecret: String?,
        clientAssertionType: String?,
        clientAssertion: String?,
    ): OAuthIntrospectTokenResponse {
        val parameters = parametersOf(
            audiences = emptyList(),
            TOKEN to token,
            CLIENT to clientId,
            PROOF_FIELD to clientSecret,
            ASSERTION_TYPE to clientAssertionType,
            ASSERTION to clientAssertion,
        )
        return introspectTokenVerdicts.answer { inquiry, desk ->
            val found = proven(inquiry, parameters).flatMap { proof ->
                desk.tokens().flatMap { tokens -> tokens.introspect(proof, parameters) }
            }
            found.map { introspected ->
                val issuer = desk.rules.tokens.issuerOf(desk.tenant)
                val answer = introspected?.let { known -> activeOf(known, issuer) }
                OAuthIntrospectTokenResponse.Ok(answer ?: OAuthIntrospection(active = false))
            }
        }
    }

    override suspend fun revokeToken(
        tenant: String,
        token: String,
        tokenTypeHint: String?,
        clientId: String?,
        clientSecret: String?,
        clientAssertionType: String?,
        clientAssertion: String?,
    ): OAuthRevokeTokenResponse {
        val parameters = parametersOf(
            audiences = emptyList(),
            TOKEN to token,
            CLIENT to clientId,
            PROOF_FIELD to clientSecret,
            ASSERTION_TYPE to clientAssertionType,
            ASSERTION to clientAssertion,
        )
        return revokeTokenVerdicts.answer { inquiry, desk ->
            val revoked = proven(inquiry, parameters).flatMap { proof ->
                desk.tokens().flatMap { tokens -> tokens.revoke(proof, parameters) }
            }
            revoked.map { OAuthRevokeTokenResponse.Ok }
        }
    }

    override suspend fun describeSubject(tenant: String): OAuthDescribeSubjectResponse =
        describeSubjectVerdicts.answer { _, desk ->
            desk.subjects.describe(AccessAuthorizer.caller()).map { claims -> OAuthDescribeSubjectResponse.Ok(claims) }
        }

    private fun activeOf(token: Introspected, issuer: String): OAuthIntrospection = OAuthIntrospection(
        active = true,
        sub = token.subject,
        clientId = token.client,
        scope = Scopes.text(token.scopes),
        exp = token.expiresAt?.epochSeconds,
        aud = token.audiences.takeIf { names -> names.isNotEmpty() },
        sid = token.session,
        iss = issuer,
    )

    private fun proven(inquiry: Inquiry, parameters: Parameters): Outcome<ClientProof, OAuthFault> {
        val proof = ProofReader.read(inquiry, parameters)
        return proof?.let { found -> Outcome.Success(found) } ?: Outcome.Failure(OAuthFault.refusedClient)
    }

    private fun parametersOf(audiences: List<String>, vararg given: Pair<String, String?>): Parameters {
        val named = given.mapNotNull { (name, value) -> value?.let { found -> name to found } }
        return Parameters(named + audiences.map { audience -> "audience" to audience })
    }

    private fun answerOf(answer: TokenAnswer): OAuthTokenAnswer = OAuthTokenAnswer(
        accessToken = answer.access,
        tokenType = "Bearer",
        expiresIn = answer.lifetime.inWholeSeconds,
        scope = Scopes.text(answer.scopes),
        refreshToken = answer.refresh?.let(Wire::shown),
        idToken = answer.identity,
        issuedTokenType = ACCESS.takeIf { answer.isExchanged },
    )
}
