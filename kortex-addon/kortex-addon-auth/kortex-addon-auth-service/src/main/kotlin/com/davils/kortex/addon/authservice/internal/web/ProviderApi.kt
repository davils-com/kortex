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
import com.davils.kore.core.outcome.map
import com.davils.kortex.addon.authguard.Assurance
import com.davils.kortex.addon.authservice.GrantKind
import com.davils.kortex.addon.authservice.TokenAlgorithm
import com.davils.kortex.addon.authservice.api.oauth.model.OAuthKeySet
import com.davils.kortex.addon.authservice.api.oauth.model.OAuthProvider
import com.davils.kortex.addon.authservice.api.oauth.operation.OAuthDescribeProviderResponse
import com.davils.kortex.addon.authservice.api.oauth.operation.OAuthDescribeServerResponse
import com.davils.kortex.addon.authservice.api.oauth.operation.OAuthListKeysResponse
import com.davils.kortex.addon.authservice.api.oauth.server.OAuthProviderService
import com.davils.kortex.addon.authservice.internal.authorization.Prompts
import com.davils.kortex.addon.authservice.internal.client.ClientChecks
import com.davils.kortex.addon.authservice.internal.oauth.Scopes
import com.davils.kortex.addon.authservice.internal.token.Claims
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

internal class ProviderApi : OAuthProviderService {
    private val describeProviderVerdicts: Verdicts<OAuthDescribeProviderResponse> = Verdicts(
        missing = OAuthDescribeProviderResponse::NotFound,
        unavailable = OAuthDescribeProviderResponse::ServiceUnavailable,
    )

    private val describeServerVerdicts: Verdicts<OAuthDescribeServerResponse> = Verdicts(
        missing = OAuthDescribeServerResponse::NotFound,
        unavailable = OAuthDescribeServerResponse::ServiceUnavailable,
    )

    private val listKeysVerdicts: Verdicts<OAuthListKeysResponse> = Verdicts(
        missing = OAuthListKeysResponse::NotFound,
        unavailable = OAuthListKeysResponse::ServiceUnavailable,
    )

    override suspend fun describeProvider(tenant: String): OAuthDescribeProviderResponse =
        describeProviderVerdicts.answer { _, desk ->
            Outcome.Success(OAuthDescribeProviderResponse.Ok(providerOf(desk)))
        }

    override suspend fun describeServer(tenant: String): OAuthDescribeServerResponse =
        describeServerVerdicts.answer { _, desk ->
            Outcome.Success(OAuthDescribeServerResponse.Ok(providerOf(desk)))
        }

    override suspend fun listKeys(tenant: String): OAuthListKeysResponse = listKeysVerdicts.answer { _, desk ->
        desk.published().map { keys -> OAuthListKeysResponse.Ok(OAuthKeySet(membersOf(keys))) }
    }

    private fun membersOf(keys: String): List<Map<String, JsonElement>> {
        val document = Json.parseToJsonElement(keys).jsonObject
        return document.getValue("keys").jsonArray.map { key -> key.jsonObject }
    }

    private fun providerOf(desk: Desk): OAuthProvider {
        val issuer = desk.rules.tokens.issuerOf(desk.tenant)
        return OAuthProvider(
            issuer = issuer,
            authorizationEndpoint = "$issuer/authorize",
            tokenEndpoint = "$issuer/token",
            userinfoEndpoint = "$issuer/userinfo",
            jwksUri = "$issuer/keys",
            endSessionEndpoint = "$issuer/logout",
            introspectionEndpoint = "$issuer/token/introspection",
            revocationEndpoint = "$issuer/token/revocation",
            pushedAuthorizationRequestEndpoint = "$issuer/authorize/requests",
            scopesSupported = Scopes.standard.toList(),
            responseTypesSupported = listOf("code"),
            responseModesSupported = listOf("query"),
            grantTypesSupported = GrantKind.entries.map(GrantKind::reference),
            subjectTypesSupported = listOf("public"),
            idTokenSigningAlgValuesSupported = TokenAlgorithm.entries.map { kind -> kind.signature.algorithmName },
            tokenEndpointAuthMethodsSupported = methods,
            tokenEndpointAuthSigningAlgValuesSupported = ClientChecks.algorithms.map { kind -> kind.algorithmName },
            codeChallengeMethodsSupported = listOf("S256"),
            acrValuesSupported = Assurance.entries.map(Assurance::reference),
            promptValuesSupported = Prompts.known.toList(),
            claimsSupported = Claims.standard,
            authorizationResponseIssParameterSupported = true,
        )
    }

    private companion object {
        private val methods: List<String> =
            listOf("none", "client_secret_basic", "client_secret_post", "private_key_jwt")
    }
}
