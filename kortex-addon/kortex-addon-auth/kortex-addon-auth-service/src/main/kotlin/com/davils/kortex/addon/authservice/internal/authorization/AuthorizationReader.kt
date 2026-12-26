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

package com.davils.kortex.addon.authservice.internal.authorization

import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.addon.authguard.Assurance
import com.davils.kortex.addon.authservice.GrantKind
import com.davils.kortex.addon.authservice.OAuthClient
import com.davils.kortex.addon.authservice.internal.oauth.Addresses
import com.davils.kortex.addon.authservice.internal.oauth.OAuthErrorCode
import com.davils.kortex.addon.authservice.internal.oauth.OAuthFault
import com.davils.kortex.addon.authservice.internal.oauth.Parameters
import com.davils.kortex.addon.authservice.internal.oauth.Scopes
import kotlin.time.Duration.Companion.seconds

private const val LONGEST: Int = 1_000
private const val STATE: String = "state"
private const val NONCE: String = "nonce"
private const val HINT: String = "login_hint"
private const val AGE: String = "max_age"
private const val PROMPT: String = "prompt"
private val challenges: Regex = Regex("[A-Za-z0-9_-]{43}")
private val ages: LongRange = 0L..Int.MAX_VALUE
private val texts: Set<String> = setOf(STATE, NONCE, HINT)

internal class AuthorizationReader(private val client: OAuthClient) {
    fun read(parameters: Parameters, isPushed: Boolean): Outcome<AuthorizationRequest, AuthorizationRefusal> {
        val redirect = parameters["redirect_uri"].takeIf { !parameters.isAmbiguous }
        val isKnown = redirect != null && Addresses.isKnown(redirect, client.redirects)
        if (!isKnown) return Outcome.Failure(AuthorizationRefusal(unknownAddress))
        return read(parameters = parameters, redirect = redirect, error = errorOf(parameters, isPushed))
    }

    private fun read(
        parameters: Parameters,
        redirect: String,
        error: OAuthFault?,
    ): Outcome<AuthorizationRequest, AuthorizationRefusal> {
        if (error == null) return Outcome.Success(requestOf(parameters, redirect))
        val state = parameters[STATE]?.take(LONGEST)
        return Outcome.Failure(AuthorizationRefusal(error = error, redirect = redirect, state = state))
    }

    private fun requestOf(parameters: Parameters, redirect: String): AuthorizationRequest {
        val demanded = parameters.words("acr_values")?.mapNotNull(Assurance::of)
        return AuthorizationRequest(
            redirect = redirect,
            challenge = parameters["code_challenge"].orEmpty(),
            scopes = Scopes.asked(parameters, client),
            audiences = parameters.audiences.ifEmpty { client.audiences },
            state = parameters[STATE],
            nonce = parameters[NONCE],
            prompts = parameters.words(PROMPT).orEmpty(),
            maximumAge = parameters[AGE]?.run { toLong().seconds },
            assurance = demanded?.minOrNull(),
            loginHint = parameters[HINT],
        )
    }

    private fun errorOf(parameters: Parameters, isPushed: Boolean): OAuthFault? {
        val age = parameters[AGE]
        val isAgeFitting = age == null || age.toLongOrNull() in ages
        val isDigested = parameters["code_challenge_method"] == "S256"
        val isBound = isDigested && challenges.matches(parameters["code_challenge"].orEmpty())
        val rules = listOf(
            (GrantKind.AuthorizationCode in client.grants) to unauthorized,
            (isPushed || !client.isPushRequired) to OAuthFault.request("The client has to push its request"),
            (parameters["request"] == null) to unsupportedRequest,
            (parameters["response_type"] == "code") to unsupportedType,
            (parameters["response_mode"] in setOf(null, "query")) to OAuthFault.request("Only query is supported"),
            isBound to OAuthFault.request("PKCE with S256 is needed"),
            Scopes.areAllowed(parameters, client) to Scopes.refused,
            client.audiences.containsAll(parameters.audiences) to Scopes.foreign,
            Prompts.areValid(parameters.words(PROMPT).orEmpty()) to OAuthFault.request("The prompt is not known"),
            isAgeFitting to OAuthFault.request("The max_age is no number of seconds"),
            texts.all { name -> parameters[name].orEmpty().length <= LONGEST } to OAuthFault.request("Too long"),
        )
        return rules.firstOrNull { (isMet, _) -> !isMet }?.second
    }

    private companion object {
        private val unknownAddress: OAuthFault = OAuthFault.request("The redirect_uri is not one of the client")
        private val unauthorized: OAuthFault =
            OAuthFault(OAuthErrorCode.UnauthorizedClient, "Users cannot sign in to the client")
        private val unsupportedRequest: OAuthFault =
            OAuthFault(OAuthErrorCode.RequestNotSupported, "Push the request instead of signing it")
        private val unsupportedType: OAuthFault =
            OAuthFault(OAuthErrorCode.UnsupportedResponseType, "Only code is supported")
    }
}
