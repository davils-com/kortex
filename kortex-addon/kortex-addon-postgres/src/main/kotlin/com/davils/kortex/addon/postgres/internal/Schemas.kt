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

package com.davils.kortex.addon.postgres.internal

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.addon.postgres.MigrationMode
import com.davils.kortex.addon.postgres.PostgresEvent
import com.davils.kortex.addon.postgres.SchemaPart
import com.davils.kortex.core.extension.HeldEvents
import com.davils.kortex.core.extension.StartRefusedException
import com.davils.kostgres.core.credentials.Credentials
import com.davils.kostgres.core.credentials.CredentialsProvider
import com.davils.kostgres.migration.Migrator
import com.davils.kostgres.migration.migrator

internal class Schemas(
    private val databases: Databases,
    private val ownership: Ownership?,
    private val announced: HeldEvents<PostgresEvent>,
) {
    suspend fun migrate(part: SchemaPart, mode: MigrationMode) {
        val database = databases.application
        val connected = database.connect()
        val failure = (connected as? Outcome.Failure)?.failure
        if (failure != null) throw StartRefusedException("The database could not be reached: ${failure.message}")
        val credentials = owner()
        val migrator = database.migrator(part.source) {
            table = part.history
            schema = part.schema
            isSchemaCreated = true
            owner = credentials
        }
        migrated(part = part.name, migrator = migrator, mode = mode)
        if (mode == MigrationMode.Migrate) granted { rights -> rights.part(part) }
    }

    suspend fun migrated(part: String, migrator: Migrator, mode: MigrationMode) {
        when (mode) {
            MigrationMode.Migrate -> run(part, migrator)
            MigrationMode.Validate -> validate(part, migrator)
            MigrationMode.Off -> Unit
        }
    }

    suspend fun granted(grant: suspend (Rights) -> Unit) {
        val owning = ownership ?: return
        databases.asOwner(owning) { owned -> grant(Rights(database = owned, grantee = owning.grantee)) }
    }

    suspend fun owner(): Credentials? {
        val provider: CredentialsProvider? = ownership?.credentials
        return provider?.credentials()
    }

    private suspend fun run(part: String, migrator: Migrator) {
        val outcome = migrator.migrate()
        val done = outcome.orRefuse(part)
        report(part = part, applied = done.applied.size, version = done.version)
    }

    private suspend fun validate(part: String, migrator: Migrator) {
        val plan = migrator.plan().orRefuse(part)
        val reason = "The schema of the $part is not the one the service needs: ${plan.pending.size} migrations are " +
            "pending and ${plan.drifts.size} were changed or removed"
        if (!plan.isCurrent) throw StartRefusedException(reason)
        report(part = part, applied = 0, version = plan.version)
    }

    private fun report(part: String, applied: Int, version: String?) {
        val name = databases.application.configuration.name
        announced.send(PostgresEvent.Migrated(database = name, part = part, applied = applied, version = version))
    }
}
