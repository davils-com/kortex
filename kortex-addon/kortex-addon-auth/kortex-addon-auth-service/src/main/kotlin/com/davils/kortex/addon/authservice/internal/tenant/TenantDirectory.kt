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

package com.davils.kortex.addon.authservice.internal.tenant

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.addon.authservice.internal.store.Recent
import com.davils.kortex.addon.authservice.internal.store.TenantDatabase
import com.davils.kostgres.core.failure.DatabaseFailure
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private val lifetime: Duration = 5.seconds

internal class TenantDirectory(private val database: TenantDatabase, clock: Clock) {
    private val known: Recent<String, Tenant> = Recent(clock, lifetime)

    suspend fun find(slug: String): Outcome<Tenant?, DatabaseFailure> {
        val fresh = known[slug]
        if (fresh != null) return Outcome.Success(fresh)
        val found = database.across { Tenants(this).find(slug) }
        found.getOrNull()?.let { tenant -> known.remember(slug, tenant) }
        return found
    }

    fun forget(slug: String) {
        known.forget(slug)
    }
}
