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

package com.davils.kortex.addon.authguard.internal.token

import com.davils.konnect.internetprotocol.address.IpAddress
import com.davils.kore.core.principal.Principal
import com.davils.kore.core.principal.PrincipalKind
import com.davils.kore.core.principal.principal
import com.davils.kortex.addon.authguard.Assurance
import com.davils.kortex.addon.authguard.AuthCaller
import com.davils.krypt.jose.JsonValue
import com.davils.krypt.jose.jwt.JwtClaims
import kotlin.time.Instant

internal object Callers {
    const val TOKEN: String = "token"
    private const val ADDRESS: String = "address"
    private const val CLIENT: String = "client"
    private const val SCOPES: String = "scopes"
    private const val SESSION: String = "session"
    private const val ASSURANCE: String = "assurance"
    private const val AUTHENTICATED: String = "authenticatedAt"
    private const val AGENTS: String = "agents"
    private const val SEPARATOR: String = " "

    fun principalOf(claims: JwtClaims, tenant: String, token: String): Principal {
        val isUser = claims[TokenClaims.ASSURANCE] != null
        val strength = claims.text(TokenClaims.ASSURANCE)?.let(Assurance::of)
        val since = (claims[TokenClaims.AUTHENTICATED] as? JsonValue.Integer)?.value
        val facts = listOfNotNull(
            TOKEN to token,
            CLIENT to (claims.text(TokenClaims.PARTY) ?: claims.text(TokenClaims.CLIENT)).orEmpty(),
            SCOPES to claims.scopes().joinToString(SEPARATOR),
            AGENTS to claims.actors().joinToString(SEPARATOR),
            claims.text(TokenClaims.SESSION)?.let { session -> SESSION to session },
            strength?.let { found -> ASSURANCE to found.reference },
            since?.let { seconds -> AUTHENTICATED to "$seconds" },
        )
        return principal(claims.subject.orEmpty()) {
            this.tenant = tenant
            kind = PrincipalKind.User.takeIf { isUser } ?: PrincipalKind.Service
            facts.forEach { (name, value) -> attribute(name = name, value = value) }
        }
    }

    fun at(principal: Principal, address: IpAddress?): Principal = principal(principal.id) {
        tenant = principal.tenant
        kind = principal.kind
        val known = principal.attributes
        known.names.forEach { name -> attribute(name = name, value = known[name].orEmpty()) }
        address?.let { found -> attribute(name = ADDRESS, value = "$found") }
    }

    fun addressOf(principal: Principal): IpAddress? = principal.attributes[ADDRESS]?.let(IpAddress::parseOrNull)

    fun callerOf(principal: Principal): AuthCaller? {
        val told = principal.attributes
        val tenant = principal.tenant?.takeIf { TOKEN in told } ?: return null
        return AuthCaller(
            subject = principal.id,
            tenant = tenant,
            isUser = principal.kind == PrincipalKind.User,
            client = told[CLIENT].orEmpty(),
            grantedScopes = wordsOf(told[SCOPES]).toSet(),
            passedAgents = wordsOf(told[AGENTS]),
            session = told[SESSION],
            assurance = told[ASSURANCE]?.let(Assurance::of),
            authenticatedAt = told[AUTHENTICATED]?.let { text -> Instant.fromEpochSeconds(text.toLong()) },
        )
    }

    private fun wordsOf(text: String?): List<String> {
        val words = text.orEmpty().split(SEPARATOR)
        return words.filter(String::isNotEmpty)
    }
}
