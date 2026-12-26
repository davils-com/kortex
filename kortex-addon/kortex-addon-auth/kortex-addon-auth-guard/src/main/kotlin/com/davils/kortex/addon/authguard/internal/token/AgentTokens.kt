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

import com.davils.kapi.runtime.core.security.Secret
import com.davils.kontinuity.cache.Cache
import com.davils.kontinuity.cache.cache
import com.davils.kontinuity.core.Environment
import com.davils.kore.core.principal.Principal
import com.davils.kore.core.principal.currentPrincipal
import com.davils.kortex.addon.authguard.api.client.AgentsTokenClient
import com.davils.kortex.addon.authguard.api.model.AgentsTokenRequest
import com.davils.kortex.addon.authguard.api.operation.AgentsIssueAgentTokenResult
import com.davils.krypt.core.algorithm.DigestAlgorithm
import com.davils.krypt.primitive.Crypto
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.io.bytestring.encodeToByteString
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val MOST_TOKENS: Int = 20_000
private val margin: Duration = 30.seconds
private val shortest: Duration = 1.seconds

internal class AgentTokens(
    private val client: AgentsTokenClient,
    private val crypto: Crypto,
    environment: Environment,
) {
    private val issued: Cache<String, IssuedToken> = cache(name = "auth-guard-issued", environment = environment) {
        maximumSize = MOST_TOKENS
        expireAfter { _, token -> (token.lifetime - margin).coerceAtLeast(shortest) }
    }

    suspend fun tokenFor(audience: String): Secret? {
        val service = currentCoroutineContext()[OwnTenant]
        if (service != null) return tokenOf(audience = audience, tenant = service.name, token = null)
        return currentPrincipal()?.let { caller -> tokenOf(audience, caller) }
    }

    fun forget() {
        issued.clear()
    }

    private suspend fun tokenOf(audience: String, caller: Principal): Secret? {
        val token = caller.attributes[Callers.TOKEN]
        val tenant = caller.tenant
        if (token == null || tenant == null) return null
        return tokenOf(audience = audience, tenant = tenant, token = token)
    }

    private suspend fun tokenOf(audience: String, tenant: String, token: String?): Secret {
        val owner = token?.let { text -> digestOf(text) }.orEmpty()
        val found = issued.getOrLoad("$audience $tenant $owner") {
            issue(tenant, AgentsTokenRequest(audience = audience, subjectToken = token))
        }
        return found.token
    }

    private suspend fun digestOf(token: String): String {
        val digest = crypto.digests.digest(data = token.encodeToByteString(), algorithm = DigestAlgorithm.Sha256)
        return digest.toByteArray().toHexString()
    }

    private suspend fun issue(tenant: String, request: AgentsTokenRequest): IssuedToken {
        val answer = client.issueAgentToken(tenant = tenant, body = request)
        val given = (answer as? AgentsIssueAgentTokenResult.Ok)?.body
        checkNotNull(given) { "The auth service gave no token for ${request.audience}" }
        return IssuedToken(Secret(given.token), given.lifetime.seconds)
    }
}
