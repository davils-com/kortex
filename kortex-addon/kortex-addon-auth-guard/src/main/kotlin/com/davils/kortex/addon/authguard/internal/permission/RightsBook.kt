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

package com.davils.kortex.addon.authguard.internal.permission

import com.davils.kontinuity.cache.Cache
import com.davils.kontinuity.cache.cache
import com.davils.kontinuity.core.Environment
import com.davils.kore.core.failure.attempted
import com.davils.kortex.addon.authguard.api.client.AgentsPermissionClient
import com.davils.kortex.addon.authguard.api.operation.AgentsReadPolicyResult
import com.davils.kortex.addon.authguard.api.operation.AgentsReadRightsResult
import com.davils.kortex.addon.authguard.internal.change.Freshness
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

private const val MOST_SUBJECTS: Int = 50_000
private const val MOST_TENANTS: Int = 1_000
private val lifetime: Duration = 5.minutes

internal class RightsBook(
    private val client: AgentsPermissionClient,
    private val freshness: Freshness,
    outage: Duration,
    environment: Environment,
) {
    private val policies: Cache<String, HeldPolicy> = cache(name = "auth-guard-policies", environment = environment) {
        maximumSize = MOST_TENANTS
        expireAfterWrite = lifetime
        staleOnFailure = outage
    }

    private val rights: Cache<String, HeldRights> = cache(name = "auth-guard-rights", environment = environment) {
        maximumSize = MOST_SUBJECTS
        expireAfterWrite = lifetime
        staleOnFailure = outage
    }

    suspend fun policyOf(tenant: String): CompiledPolicy? {
        val known = policies.peek(tenant)
        val isOutdated = known != null && !freshness.isFresh(known.since, setOf(known.key))
        if (isOutdated) policies.remove(tenant)
        return attempted { policies.getOrLoad(tenant, ::readPolicy) }.getOrNull()?.policy
    }

    suspend fun rightsOf(subject: Subject): HeldRights? {
        val known = rights.peek(subject.key)
        val isOutdated = known != null && !freshness.isFresh(known.since, known.keys)
        if (isOutdated) rights.remove(subject.key)
        return attempted { rights.getOrLoad(subject.key) { readRights(subject) } }.getOrNull()
    }

    private suspend fun readPolicy(tenant: String): HeldPolicy {
        val since = freshness.now()
        val read = client.readPolicy(tenant) as? AgentsReadPolicyResult.Ok
        val policy = checkNotNull(read) { "The auth service did not tell the policy of a tenant" }.body
        return HeldPolicy(policy = CompiledPolicy(policy), since = since, key = policyKey(tenant))
    }

    private suspend fun readRights(subject: Subject): HeldRights {
        val since = freshness.now()
        val read = client.readRights(tenant = subject.tenant, kind = subject.kind, subject = subject.id)
        val told = checkNotNull(read as? AgentsReadRightsResult.Ok) { "The auth service did not tell the rights" }
        val rights = told.body
        val groups = rights.groups.map { group -> rightsKey(tenant = subject.tenant, subject = "group:$group") }
        return HeldRights(grants = rights.grants, since = since, keys = groups.toSet() + subject.key)
    }

    companion object {
        fun policyKey(tenant: String): String = "$tenant policy"

        fun rightsKey(tenant: String, subject: String): String = "$tenant $subject"
    }
}
