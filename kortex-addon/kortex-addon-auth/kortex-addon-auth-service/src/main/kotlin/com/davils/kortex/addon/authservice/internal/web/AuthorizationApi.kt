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
import com.davils.kore.core.outcome.getOrNull
import com.davils.kore.core.outcome.map
import com.davils.kore.core.outcome.mapFailure
import com.davils.kortex.addon.authservice.api.oauth.model.OAuthPushedAuthorization
import com.davils.kortex.addon.authservice.api.oauth.operation.OAuthAuthorizeResponse
import com.davils.kortex.addon.authservice.api.oauth.operation.OAuthEndLoginResponse
import com.davils.kortex.addon.authservice.api.oauth.operation.OAuthPushAuthorizationResponse
import com.davils.kortex.addon.authservice.api.oauth.server.OAuthAuthorizationService
import com.davils.kortex.addon.authservice.internal.authorization.Authorizing
import com.davils.kortex.addon.authservice.internal.authorization.Beginning
import com.davils.kortex.addon.authservice.internal.authorization.Pushing
import com.davils.kortex.addon.authservice.internal.client.ClientProof
import com.davils.kortex.addon.authservice.internal.oauth.OAuthFault
import com.davils.kortex.addon.authservice.internal.oauth.Parameters
import com.davils.kostgres.core.failure.DatabaseFailure

internal class AuthorizationApi : OAuthAuthorizationService {
    private val authorizeVerdicts: Verdicts<OAuthAuthorizeResponse> = Verdicts(
        missing = OAuthAuthorizeResponse::NotFound,
        unavailable = OAuthAuthorizeResponse::ServiceUnavailable,
        refused = OAuthAuthorizeResponse::BadRequest,
    )

    private val pushAuthorizationVerdicts: Verdicts<OAuthPushAuthorizationResponse> = Verdicts(
        missing = OAuthPushAuthorizationResponse::NotFound,
        unavailable = OAuthPushAuthorizationResponse::ServiceUnavailable,
        refused = OAuthPushAuthorizationResponse::BadRequest,
        unproven = OAuthPushAuthorizationResponse::Unauthorized,
    )

    private val endLoginVerdicts: Verdicts<OAuthEndLoginResponse> = Verdicts(
        missing = OAuthEndLoginResponse::NotFound,
        unavailable = OAuthEndLoginResponse::ServiceUnavailable,
        refused = OAuthEndLoginResponse::BadRequest,
    )

    override suspend fun authorize(
        tenant: String,
        responseType: String?,
        clientId: String?,
        redirectUri: String?,
        scope: String?,
        state: String?,
        nonce: String?,
        codeChallenge: String?,
        codeChallengeMethod: String?,
        responseMode: String?,
        prompt: String?,
        maxAge: String?,
        acrValues: String?,
        loginHint: String?,
        signedRequest: String?,
        requestUri: String?,
        audience: List<String>?,
        resource: List<String>?,
    ): OAuthAuthorizeResponse = authorizeVerdicts.answer { inquiry, desk ->
        val session = inquiry.session?.let { token -> desk.resume(token).getOrNull() }
        val begun = desk.authorizing.begin(inquiry.query, session)
        located(begun).map { location -> OAuthAuthorizeResponse.SeeOther(location) }
    }

    override suspend fun pushAuthorization(
        tenant: String,
        responseType: String?,
        clientId: String?,
        redirectUri: String?,
        scope: String?,
        state: String?,
        nonce: String?,
        codeChallenge: String?,
        codeChallengeMethod: String?,
        responseMode: String?,
        prompt: String?,
        maxAge: String?,
        acrValues: String?,
        loginHint: String?,
        signedRequest: String?,
        clientSecret: String?,
        clientAssertionType: String?,
        clientAssertion: String?,
        audience: List<String>?,
        resource: List<String>?,
    ): OAuthPushAuthorizationResponse {
        val given = listOf(
            "response_type" to responseType,
            "client_id" to clientId,
            "redirect_uri" to redirectUri,
            "scope" to scope,
            "state" to state,
            "nonce" to nonce,
            "code_challenge" to codeChallenge,
            "code_challenge_method" to codeChallengeMethod,
            "response_mode" to responseMode,
            "prompt" to prompt,
            "max_age" to maxAge,
            "acr_values" to acrValues,
            "login_hint" to loginHint,
            "request" to signedRequest,
            "client_secret" to clientSecret,
            "client_assertion_type" to clientAssertionType,
            "client_assertion" to clientAssertion,
        )
        val named = given.mapNotNull { (name, value) -> value?.let { found -> name to found } }
        val audiences = audience.orEmpty() + resource.orEmpty()
        val parameters = Parameters(named + audiences.map { found -> "audience" to found })
        return pushAuthorizationVerdicts.answer { inquiry, desk ->
            val proof = ProofReader.read(inquiry, parameters)
            pushed(desk = desk, proof = proof, parameters = parameters)
        }
    }

    override suspend fun endLogin(
        tenant: String,
        idTokenHint: String?,
        clientId: String?,
        postLogoutRedirectUri: String?,
        state: String?,
    ): OAuthEndLoginResponse = endLoginVerdicts.answer { inquiry, desk ->
        val left = desk.chain().flatMap { keys ->
            located(desk.leaving.leave(parameters = inquiry.query, keys = keys, origin = inquiry.origin))
        }
        left.map { location -> OAuthEndLoginResponse.SeeOther(location) }
    }

    private suspend fun pushed(
        desk: Desk,
        proof: ClientProof?,
        parameters: Parameters,
    ): Outcome<OAuthPushAuthorizationResponse, OAuthFault> {
        val known = proof ?: return Outcome.Failure(OAuthFault.refusedClient)
        val pushed = desk.authorizing.push(known, parameters).mapFailure { OAuthFault.unavailable }
        return pushed.flatMap { result ->
            when (result) {
                is Pushing.Accepted -> {
                    val address = Authorizing.addressOf(result.token)
                    val answer = OAuthPushedAuthorization(address, result.lifetime.inWholeSeconds)
                    Outcome.Success(OAuthPushAuthorizationResponse.Created(answer))
                }

                is Pushing.Refused -> {
                    Outcome.Failure(result.error)
                }
            }
        }
    }

    private fun located(begun: Outcome<Beginning, DatabaseFailure>): Outcome<String, OAuthFault> {
        val answered = begun.mapFailure { OAuthFault.unavailable }
        return answered.flatMap { beginning ->
            when (beginning) {
                is Beginning.Redirected -> Outcome.Success(beginning.location)
                is Beginning.Refused -> Outcome.Failure(beginning.error)
            }
        }
    }
}
