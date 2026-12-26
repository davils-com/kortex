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

package com.davils.kortex.addon.authguard.fixture

import com.davils.kortex.addon.authguard.Assurance
import com.davils.kortex.addon.authguard.api.model.AgentsChange
import com.davils.kortex.addon.authguard.api.model.AgentsChangeList
import com.davils.kortex.addon.authguard.api.model.AgentsError
import com.davils.kortex.addon.authguard.api.model.AgentsErrorCode
import com.davils.kortex.addon.authguard.api.model.AgentsPermission
import com.davils.kortex.addon.authguard.api.model.AgentsPermissionList
import com.davils.kortex.addon.authguard.api.model.AgentsPolicy
import com.davils.kortex.addon.authguard.api.model.AgentsRights
import com.davils.kortex.addon.authguard.api.model.AgentsRoleGrant
import com.davils.kortex.addon.authguard.api.model.AgentsSubjectKind
import com.davils.kortex.addon.authguard.api.model.AgentsTenant
import com.davils.kortex.addon.authguard.api.model.AgentsToken
import com.davils.kortex.addon.authguard.api.model.AgentsTokenRequest
import com.davils.kortex.addon.authguard.api.operation.AgentsDeclarePermissionsResponse
import com.davils.kortex.addon.authguard.api.operation.AgentsDescribeTenantResponse
import com.davils.kortex.addon.authguard.api.operation.AgentsIssueAgentTokenResponse
import com.davils.kortex.addon.authguard.api.operation.AgentsListChangesResponse
import com.davils.kortex.addon.authguard.api.operation.AgentsReadPolicyResponse
import com.davils.kortex.addon.authguard.api.operation.AgentsReadRightsResponse
import com.davils.kortex.addon.authguard.api.server.AgentsChangeService
import com.davils.kortex.addon.authguard.api.server.AgentsPermissionService
import com.davils.kortex.addon.authguard.api.server.AgentsTenantService
import com.davils.kortex.addon.authguard.api.server.AgentsTokenService
import com.davils.krypt.core.algorithm.KeyType
import com.davils.krypt.jose.JoseKey
import com.davils.krypt.jose.JsonValue
import com.davils.krypt.jose.jwk.JsonWebKeys
import com.davils.krypt.jose.jwk.JwkSet
import com.davils.krypt.jose.jws.JwsAlgorithm
import com.davils.krypt.jose.jwt.Jwt
import com.davils.krypt.jose.jwt.jwtClaims
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.primitive.key.KeyPair
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

internal class Issuer private constructor(private val crypto: Crypto, @Volatile private var pair: KeyPair) :
    AgentsChangeService,
    AgentsTenantService,
    AgentsTokenService,
    AgentsPermissionService {
    private val changes: MutableList<AgentsChange> = CopyOnWriteArrayList()
    val asked: MutableMap<String, Int> = ConcurrentHashMap()
    val requests: MutableList<AgentsTokenRequest> = CopyOnWriteArrayList()

    val declared: MutableList<AgentsPermission> = CopyOnWriteArrayList()
    val roles: MutableMap<String, List<AgentsRoleGrant>> = ConcurrentHashMap()

    @Volatile
    var policy: AgentsPolicy = AgentsPolicy(version = 0, roles = emptyList(), units = emptyList())

    @Volatile
    var isForeign: Boolean = false

    @Volatile
    var isBroken: Boolean = false

    @Volatile
    var isSecretive: Boolean = false

    @Volatile
    var strangeKeys: String? = null

    @Volatile
    private var keyId: String = "first"

    suspend fun rotate() {
        pair = crypto.keys.generate(KeyType.P256)
        keyId = "second"
    }

    fun end(kind: String, subject: String, tenant: String = TENANT) {
        val now = Clock.System.now()
        val until = (now + 5.minutes).takeIf { kind != "keys" }
        changes += AgentsChange(tenant = tenant, kind = kind, subject = subject, at = now, until = until)
    }

    suspend fun token(
        lifetime: Duration = 5.minutes,
        party: String = "$ADDRESS/$TENANT",
        audiences: List<String> = listOf(AGENT),
        type: String = "at+jwt",
        key: KeyPair = pair,
        facts: Map<String, JsonValue> = user,
        isDated: Boolean = true,
    ): String {
        val until = Clock.System.now() + lifetime
        val claims = jwtClaims {
            issuer = party
            tokenSubject = USER
            audience = audiences
            issuedAt = (minOf(a = Clock.System.now(), b = until) - 1.minutes).takeIf { isDated }
            expiresAt = until
            facts.forEach { (name, value) -> claim(name, value) }
        }
        val named = JoseKey.Private(key.privateKey, keyId)
        return Jwt(crypto).sign(claims = claims, key = named, algorithm = JwsAlgorithm.ES256, type = type)
    }

    suspend fun stranger(): KeyPair = crypto.keys.generate(KeyType.P256)

    fun published(): List<ByteArray> {
        val pem = crypto.keys.encodePem(pair.publicKey)
        return listOf(pair.publicKey.encoded.toByteArray(), pem.encodeToByteArray())
    }

    override suspend fun listChanges(after: String?, page: String?): AgentsListChangesResponse {
        val begin = (page?.substringAfter('-') ?: after ?: "0").toInt()
        val end = minOf(a = begin + PAGE, b = changes.size)
        val listed = AgentsChangeList(
            position = "${changes.size}",
            page = "0-$end".takeIf { end < changes.size },
            isWhole = after == null,
            address = ADDRESS,
            changes = changes.subList(fromIndex = begin, toIndex = end).toList(),
        )
        return AgentsListChangesResponse.ServiceUnavailable(unavailable).takeIf { isBroken }
            ?: AgentsListChangesResponse.Ok(listed)
    }

    override suspend fun describeTenant(tenant: String): AgentsDescribeTenantResponse {
        val _ = asked.merge(tenant, 1, Int::plus)
        val public = JsonWebKeys(crypto).of(pair.publicKey, keyId, algorithm = "ES256")
        val ownKeys = JwkSet(listOf(public)).encode()
        val known = AgentsTenant(name = tenant, issuer = "$ADDRESS/$tenant", keys = strangeKeys ?: ownKeys)
        return AgentsDescribeTenantResponse.ServiceUnavailable(unavailable).takeIf { isBroken }
            ?: AgentsDescribeTenantResponse.Ok(known).takeIf { tenant == TENANT }
            ?: AgentsDescribeTenantResponse.NotFound(AgentsError(AgentsErrorCode.UNKNOWN))
    }

    override suspend fun issueAgentToken(tenant: String, body: AgentsTokenRequest): AgentsIssueAgentTokenResponse {
        requests += body
        val token = AgentsToken(token = "for ${body.audience}", lifetime = 300)
        return AgentsIssueAgentTokenResponse.Ok(token).takeIf { body.audience == FRIEND }
            ?: AgentsIssueAgentTokenResponse.Forbidden(AgentsError(AgentsErrorCode.REFUSED))
    }

    override suspend fun readPolicy(tenant: String): AgentsReadPolicyResponse =
        AgentsReadPolicyResponse.ServiceUnavailable(unavailable).takeIf { isBroken }
            ?: AgentsReadPolicyResponse.Ok(policy)

    override suspend fun readRights(
        tenant: String,
        kind: AgentsSubjectKind,
        subject: String,
    ): AgentsReadRightsResponse {
        val rights = AgentsRights(groups = listOf("g-1"), grants = roles["${kind.value}:$subject"].orEmpty())
        return AgentsReadRightsResponse.ServiceUnavailable(unavailable).takeIf { isBroken || isSecretive }
            ?: AgentsReadRightsResponse.Ok(rights)
    }

    override suspend fun declarePermissions(body: AgentsPermissionList): AgentsDeclarePermissionsResponse {
        declared += body.permissions
        return AgentsDeclarePermissionsResponse.NoContent.takeUnless { isForeign }
            ?: AgentsDeclarePermissionsResponse.Forbidden(AgentsError(AgentsErrorCode.REFUSED))
    }

    companion object {
        const val NAME: String = "auth"
        const val AGENT: String = "orders"
        const val FRIEND: String = "payment"
        const val TENANT: String = "acme"
        const val USER: String = "ada"
        const val ADDRESS: String = "https://example.org/auth"
        const val SESSION: String = "s-1"
        const val GRANT: String = "g-1"
        const val CLIENT: String = "shop"
        private const val PAGE: Int = 2
        private val unavailable: AgentsError = AgentsError(AgentsErrorCode.UNAVAILABLE)
        val service: Map<String, JsonValue> = mapOf(
            "client_id" to JsonValue.Text(CLIENT),
            "scope" to JsonValue.Text("orders.read"),
        )
        private val login: Map<String, JsonValue> = mapOf(
            "sid" to JsonValue.Text(SESSION),
            "grant_id" to JsonValue.Text(GRANT),
            "acr" to JsonValue.Text(Assurance.Single.reference),
            "auth_time" to JsonValue.Integer(1),
        )
        val user: Map<String, JsonValue> = service + login

        suspend fun create(): Issuer {
            val crypto = Crypto()
            return Issuer(crypto, crypto.keys.generate(KeyType.P256))
        }
    }
}
