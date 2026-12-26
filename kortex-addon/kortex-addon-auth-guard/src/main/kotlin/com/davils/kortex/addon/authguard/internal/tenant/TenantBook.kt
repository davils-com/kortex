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

package com.davils.kortex.addon.authguard.internal.tenant

import com.davils.kontinuity.cache.Cache
import com.davils.kontinuity.cache.cache
import com.davils.kontinuity.core.Environment
import com.davils.kore.core.failure.attempted
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.addon.authguard.api.client.AgentsTenantClient
import com.davils.kortex.addon.authguard.api.model.AgentsTenant
import com.davils.kortex.addon.authguard.api.operation.AgentsDescribeTenantResult
import com.davils.krypt.jose.JoseKey
import com.davils.krypt.jose.jwk.JsonWebKeys
import com.davils.krypt.jose.jws.JwsAlgorithm
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val MOST_TENANTS: Int = 10_000
private const val MOST_STRANGERS: Int = 8
private val lifetime: Duration = 5.minutes
private val absence: Duration = 10.seconds
private val pause: Duration = 5.seconds
private val algorithms: Map<String?, JwsAlgorithm> =
    listOf(JwsAlgorithm.ES384, JwsAlgorithm.ES256).associateBy(JwsAlgorithm::algorithmName)

internal class TenantBook(
    private val client: AgentsTenantClient,
    private val webKeys: JsonWebKeys,
    outage: Duration,
    environment: Environment,
) {
    private val known: Cache<String, Lookup> = cache(name = "auth-guard-tenants", environment = environment) {
        maximumSize = MOST_TENANTS
        staleOnFailure = outage
        expireAfter { _, found -> lifetime.takeIf { found is Lookup.Known } ?: absence }
    }

    private val renewed: Cache<String, Lookup> = cache(name = "auth-guard-renewals", environment = environment) {
        maximumSize = MOST_TENANTS
        expireAfterWrite = pause
    }

    private val seen: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val strangers: Semaphore = Semaphore(MOST_STRANGERS)

    suspend fun find(name: String): TenantKeys? =
        keysOf(attempted { known.getOrLoad(name) { wanted -> reached(wanted) } }.getOrNull())

    suspend fun renew(name: String): TenantKeys? {
        val found = attempted { renewed.getOrLoad(name, ::read) }.getOrNull()
        found?.let { fresh -> known.put(name, fresh) }
        return keysOf(found)
    }

    suspend fun refresh(name: String) {
        renewed.remove(name)
        if (name in seen && renew(name) == null) known.remove(name)
    }

    private suspend fun reached(name: String): Lookup {
        val isSeen = name in seen
        if (isSeen) return read(name)
        val found = strangers.withPermit { read(name) }
        if (found is Lookup.Known && seen.size < MOST_TENANTS) seen.add(name)
        return found
    }

    private fun keysOf(found: Lookup?): TenantKeys? = (found as? Lookup.Known)?.keys

    private suspend fun read(name: String): Lookup {
        val answer = client.describeTenant(name)
        if (answer is AgentsDescribeTenantResult.Ok) return Lookup.Known(keysOf(answer.body))
        check(answer is AgentsDescribeTenantResult.NotFound) { "The auth service did not describe a tenant" }
        return Lookup.Unknown
    }

    private suspend fun keysOf(tenant: AgentsTenant): TenantKeys {
        val set = webKeys.decodeSet(tenant.keys).getOrNull()
        val listed = set?.keys.orEmpty().filter { key -> key.algorithm in algorithms }
        val keys: List<JoseKey> = listed.mapNotNull { key -> webKeys.key(key).getOrNull() }
        check(keys.isNotEmpty()) { "The auth service named no key of a tenant" }
        val named = algorithms.filterKeys { name -> listed.any { key -> key.algorithm == name } }
        return TenantKeys(name = tenant.name, issuer = tenant.issuer, keys = keys, algorithms = named.values.toSet())
    }
}
