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

package com.davils.kortex.addon.authservice.internal.permission

import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.addon.authguard.api.model.AgentsPermission
import com.davils.kortex.addon.authguard.api.model.AgentsPolicy
import com.davils.kortex.addon.authguard.api.model.AgentsRights
import com.davils.kortex.addon.authservice.internal.store.TenantDatabase
import com.davils.kortex.addon.authservice.internal.tenant.Tenant
import com.davils.kortex.addon.authservice.internal.tenant.TenantDirectory
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.transaction.Transaction
import kotlin.time.Clock
import kotlin.uuid.Uuid

internal class PolicyDesk(
    private val directory: TenantDirectory,
    private val database: TenantDatabase,
    private val clock: Clock,
) {
    suspend fun policyOf(slug: String): Outcome<AgentsPolicy?, DatabaseFailure> =
        within(slug) { owner -> RightsReader(this, owner).book().policy }

    suspend fun rightsOf(slug: String, subject: Subject): Outcome<AgentsRights?, DatabaseFailure> =
        within(slug) { owner -> RightsReader(this, owner).rightsOf(subject, clock.now()) }

    suspend fun declare(owner: String, permissions: List<AgentsPermission>): Outcome<Boolean, DatabaseFailure> {
        val isReserved = owner != AdminPermissions.OWNER && permissions.any { found -> found.name.startsWith(RESERVED) }
        if (isReserved) return Outcome.Success(false)
        return database.across { Catalog(this).declare(owner, permissions, clock.now()) }
    }

    private suspend fun <T : Any> within(
        slug: String,
        block: suspend Transaction.(Uuid) -> T,
    ): Outcome<T?, DatabaseFailure> = when (val found = directory.find(slug)) {
        is Outcome.Failure -> {
            found
        }

        is Outcome.Success -> {
            found.value.read(block)
        }
    }

    private suspend fun <T : Any> Tenant?.read(block: suspend Transaction.(Uuid) -> T): Outcome<T?, DatabaseFailure> {
        if (this == null) return Outcome.Success(null)
        return database.read(id) { block(id) }
    }

    private companion object {
        private const val RESERVED: String = "auth."
    }
}
