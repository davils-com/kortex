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

package com.davils.kortex.addon.authservice.internal.token

import com.davils.kortex.addon.authservice.internal.grant.Grant
import com.davils.kortex.addon.authservice.internal.key.KeyChain
import com.davils.kortex.addon.authservice.internal.login.Toolbox
import com.davils.kortex.addon.authservice.internal.oauth.Scopes
import com.davils.kortex.addon.authservice.internal.oauth.TokenRules
import com.davils.kortex.addon.authservice.internal.tenant.Tenant
import com.davils.krypt.jose.JsonValue
import com.davils.krypt.jose.jwt.Jwt
import com.davils.krypt.jose.jwt.JwtClaims
import com.davils.krypt.jose.jwt.jwtClaims
import kotlin.time.Instant

internal class TokenSigner(
    private val tenant: Tenant,
    private val tools: Toolbox,
    private val rules: TokenRules,
    private val keys: KeyChain,
) {
    private val jwt: Jwt = Jwt(tools.crypto)

    suspend fun sign(issued: IssuedTokens): TokenAnswer {
        val at = tools.clock.now()
        val holder = issued.holder
        val expiresAt = minOf(a = at + rules.access, b = holder.expiresAt)
        val isIdentified = Scopes.OPENID in holder.scopes
        val identity = issued.grant?.takeIf { isIdentified }?.let { grant ->
            signed(identityOf(grant = grant, nonce = issued.nonce, at = at), "JWT")
        }
        return TokenAnswer(
            access = signed(accessOf(holder = holder, at = at, expiresAt = expiresAt), ACCESS_TYPE),
            lifetime = expiresAt - at,
            scopes = holder.scopes,
            refresh = issued.refresh,
            identity = identity,
            isExchanged = issued.isExchanged,
        )
    }

    private fun accessOf(holder: Holder, at: Instant, expiresAt: Instant): JwtClaims {
        val owner = rules.issuerOf(tenant)
        val isOwn = Scopes.OPENID in holder.scopes || holder.audiences.isEmpty()
        val named = holder.audiences + listOfNotNull(owner.takeIf { isOwn })
        val id = "${tools.ids.next()}"
        return jwtClaims {
            issuer = owner
            tokenSubject = holder.subject
            audience = named.toList()
            issuedAt = at
            this.expiresAt = expiresAt
            jwtId = id
            claim(Claims.CLIENT, JsonValue.Text(holder.client))
            claim(Claims.SCOPE, JsonValue.Text(Scopes.text(holder.scopes)))
            holder.facts.forEach { (name, value) -> claim(name, value) }
        }
    }

    private fun identityOf(grant: Grant, nonce: String?, at: Instant): JwtClaims = jwtClaims {
        issuer = rules.issuerOf(tenant)
        tokenSubject = "${grant.account}"
        audience = listOf(grant.client)
        issuedAt = at
        expiresAt = at + rules.access
        nonce?.let { value -> claim(Claims.NONCE, JsonValue.Text(value)) }
        claim(Claims.PARTY, JsonValue.Text(grant.client))
        Holder.factsOf(grant).forEach { (name, value) -> claim(name, value) }
    }

    private suspend fun signed(claims: JwtClaims, type: String): String {
        val signer = keys.signerAt(tools.clock.now())
        return jwt.sign(claims = claims, key = signer.key, algorithm = signer.algorithm, type = type)
    }

    companion object {
        const val ACCESS_TYPE: String = "at+jwt"
    }
}
