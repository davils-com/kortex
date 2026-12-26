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

@file:OptIn(DavilsInternal::class)

package com.davils.kortex.addon.authguard.internal.token

import com.davils.kontinuity.cache.Cache
import com.davils.kontinuity.cache.cache
import com.davils.kontinuity.core.Environment
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.failure.isolated
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.addon.authguard.internal.tenant.TenantBook
import com.davils.kortex.addon.authguard.internal.tenant.TenantKeys
import com.davils.krypt.core.algorithm.DigestAlgorithm
import com.davils.krypt.jose.JsonValue
import com.davils.krypt.jose.StrictJson
import com.davils.krypt.jose.jws.Jws
import com.davils.krypt.jose.jwt.Jwt
import com.davils.krypt.jose.jwt.JwtClaims
import com.davils.krypt.jose.jwt.jwtValidator
import com.davils.krypt.primitive.Crypto
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.encodeToByteString
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

private const val LONGEST: Int = 4_096
private const val MOST_TOKENS: Int = 20_000
private const val ISSUER: String = "iss"
private val slugs: Regex = Regex("[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?")
private val lifetime: Duration = 5.minutes

internal class TokenChecks(
    private val crypto: Crypto,
    private val book: TenantBook,
    private val audience: String,
    environment: Environment,
) {
    private val jws: Jws = Jws(crypto)
    private val jwt: Jwt = Jwt(crypto)
    private val checked: Cache<ByteString, CheckedToken> = cache(
        name = "auth-guard-checked",
        environment = environment,
    ) {
        maximumSize = MOST_TOKENS
        expireAfterWrite = lifetime
    }

    suspend fun check(token: String, address: String): CheckedToken? {
        if (token.length > LONGEST) return null
        val digest = crypto.digests.digest(data = token.encodeToByteString(), algorithm = DigestAlgorithm.Sha256)
        val known = checked.peek(digest)?.takeIf { found -> book.find(found.tenant) === found.keys }
        return known ?: verified(token, address)?.also { found -> checked.put(digest, found) }
    }

    private suspend fun verified(token: String, address: String): CheckedToken? {
        val message = jws.decode(token).getOrNull()
        val tenant = message?.payload?.let { payload -> tenantOf(payload, address) } ?: return null
        val keyIds = message.signatures.map { signature -> signature.header.keyId }
        return keysOf(tenant, keyIds)?.let { keys -> validated(token, keys) }
    }

    private fun tenantOf(payload: ByteString, address: String): String? {
        val claims = StrictJson.decodeObject(payload).getOrNull()
        val issuer = (claims?.get(ISSUER) as? JsonValue.Text)?.value.orEmpty()
        val name = issuer.substringAfterLast('/')
        return name.takeIf { found -> issuer.startsWith("$address/") && slugs.matches(found) }
    }

    private suspend fun keysOf(tenant: String, keyIds: List<String?>): TenantKeys? {
        val known = book.find(tenant) ?: return null
        return known.takeIf { found -> found.holds(keyIds) } ?: book.renew(tenant)
    }

    private suspend fun validated(token: String, tenant: TenantKeys): CheckedToken? {
        val validator = jwtValidator {
            tenant.algorithms.forEach { algorithm -> algorithms(algorithm) }
            type = TokenClaims.TYPE
            issuer = tenant.issuer
            audience(audience)
            require(TokenClaims.SUBJECT, TokenClaims.CLIENT)
        }
        val valid = jwt.validate(token = token, validator = validator, keys = tenant.keys).getOrNull() ?: return null
        return isolated { checkedOf(claims = valid.claims, keys = tenant, token = token) }.getOrNull()
    }

    private fun checkedOf(claims: JwtClaims, keys: TenantKeys, token: String): CheckedToken = CheckedToken(
        keys = keys,
        subject = claims.subject.orEmpty(),
        clients = setOfNotNull(claims.text(TokenClaims.CLIENT), claims.text(TokenClaims.PARTY)),
        session = claims.text(TokenClaims.SESSION),
        grant = claims.text(TokenClaims.GRANT),
        scopes = claims.scopes(),
        issuedAt = checkNotNull(claims.issuedAt),
        expiresAt = checkNotNull(claims.expiresAt),
        principal = Callers.principalOf(claims = claims, tenant = keys.name, token = token),
    )
}
