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

import com.davils.kapi.runtime.server.security.Authorization
import com.davils.kapi.runtime.server.security.AuthorizationAttempt
import com.davils.kapi.runtime.server.security.Authorizer
import com.davils.kapi.runtime.server.security.PresentedCredential
import com.davils.kore.core.outcome.flatMap
import com.davils.kore.core.outcome.getOrNull
import com.davils.kore.core.principal.Principal
import com.davils.kore.core.principal.principal
import com.davils.kore.core.principal.requirePrincipal
import com.davils.kortex.addon.authguard.Assurance
import com.davils.kortex.addon.authservice.internal.oauth.Scopes
import com.davils.kortex.addon.authservice.internal.permission.Operator
import com.davils.kortex.addon.authservice.internal.token.Caller
import com.davils.kortex.addon.authservice.internal.token.Claims
import com.davils.kortex.addon.authservice.internal.token.id
import com.davils.kortex.addon.authservice.internal.token.scopes
import com.davils.kortex.addon.authservice.internal.token.told
import com.davils.krypt.jose.JsonValue
import com.davils.krypt.jose.jwt.JwtClaims
import kotlin.time.Instant
import kotlin.uuid.Uuid

internal class AccessAuthorizer(private val desks: suspend () -> Desks) : Authorizer {
    override suspend fun authorize(attempt: AuthorizationAttempt): Authorization {
        val credential = attempt.credential as? PresentedCredential.Token ?: return Authorization.InvalidToken
        val opened = desks().open(attempt.request.tenant)
        val claims = opened.getOrNull()?.let { desk -> claimsOf(desk, credential.token.reveal()) }
        return decided(claims, attempt.scopes)
    }

    private suspend fun claimsOf(desk: Desk, token: String): JwtClaims? {
        val read = desk.tokens().flatMap { tokens -> tokens.read(token) }
        return read.getOrNull()
    }

    private fun decided(claims: JwtClaims?, demanded: Set<String>): Authorization {
        if (claims == null) return Authorization.InvalidToken
        val scopes = claims.scopes()
        val isUser = claims.id(Claims.SUBJECT) != null && claims[Claims.ASSURANCE] != null
        val granted = Authorization.Granted(callerOf(claims, scopes)).takeIf { isUser && scopes.containsAll(demanded) }
        return granted ?: Authorization.Forbidden(demanded)
    }

    private fun callerOf(claims: JwtClaims, scopes: Set<String>): Principal = principal(claims.told(Claims.SUBJECT)) {
        attribute(name = SCOPES, value = Scopes.text(scopes))
        attribute(name = ASSURANCE, value = claims.told(Claims.ASSURANCE))
        val since = (claims[Claims.AUTHENTICATED] as? JsonValue.Integer)?.value ?: 0
        attribute(name = AUTHENTICATED, value = "$since")
    }

    companion object {
        const val SCHEME: String = "access"
        private const val SCOPES: String = "scopes"
        private const val ASSURANCE: String = "level"
        private const val AUTHENTICATED: String = "since"

        fun operatorOf(principal: Principal, network: String?): Operator? = principal.attributes[SCOPES]?.let {
            Operator(
                account = Uuid.parse(principal.id),
                assurance = Assurance.of(principal.attributes[ASSURANCE].orEmpty()) ?: Assurance.Single,
                authenticatedAt = Instant.fromEpochSeconds(principal.attributes[AUTHENTICATED]?.toLong() ?: 0),
                network = network,
            )
        }

        suspend fun caller(): Caller {
            val principal = requirePrincipal()
            val scopes = checkNotNull(principal.attributes[SCOPES]) { "The caller has no access token" }
            return Caller(account = Uuid.parse(principal.id), scopes = scopes.split(' ').toSet())
        }
    }
}
