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

import com.davils.kaddon.core.addon.AddonContext
import com.davils.katalog.core.FileSystem
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kortex.addon.postgres.MigrationMode
import com.davils.kortex.addon.postgres.MigrationsConfiguration
import com.davils.kortex.addon.postgres.PostgresConfiguration
import com.davils.kortex.addon.postgres.PostgresEvent
import com.davils.kortex.addon.postgres.PostgresSession
import com.davils.kortex.core.extension.HeldEvents
import com.davils.kortex.core.extension.StartRefusedException
import com.davils.kostgres.core.Database
import com.davils.kostgres.core.Profile
import com.davils.kostgres.core.credentials.Credentials
import com.davils.kostgres.core.name.Identifier
import com.davils.kostgres.exposed.ExposedBuilder
import com.davils.kostgres.exposed.ExposedDatabase
import com.davils.kostgres.exposed.exposed
import com.davils.kostgres.migration.MigrationSource
import com.davils.kostgres.migration.Migrator
import com.davils.kostgres.migration.migrator
import com.davils.kostgres.notification.Notifier
import com.davils.kostgres.notification.NotifierBuilder
import com.davils.kostgres.notification.notifier
import com.davils.kostgres.outbox.Outbox
import com.davils.kostgres.outbox.outbox

internal class Opening(
    private val settings: PostgresConfiguration,
    private val databases: Databases,
    private val context: AddonContext,
    private val files: FileSystem?,
    private val announced: HeldEvents<PostgresEvent>,
) {
    private val database: Database = databases.application
    private val mode: MigrationMode = settings.migrations?.mode ?: MigrationMode.Off
    private val schemas: Schemas = Schemas(
        databases = databases,
        ownership = settings.steps.ownership,
        announced = announced,
    )

    suspend fun open(): OpenPostgres {
        refusePooled()
        val owner = schemas.owner()
        val tables = settings.coordination?.let { described -> CoordinationTables(Identifier(described.schema)) }
        val outbox = settings.outbox?.let { described ->
            databases.system?.outbox { described.steps.forEach { step -> step() } }
        }
        val migrator = applicationMigrator(owner)
        reach()
        migrate(migrator = migrator, outbox = outbox, tables = tables, owner = owner)
        val session = PostgresSession(
            database = database,
            migrator = migrator,
            notifier = notifierOf(settings.steps.notifiers),
            outbox = outbox,
            exposed = exposedOf(settings.steps.queries),
            schemas = schemas,
        )
        return OpenPostgres(
            session = session,
            databases = databases,
            settings = settings,
            announced = announced,
            coordination = tables?.let { found -> coordinationOf(found) },
        )
    }

    private fun refusePooled() {
        val isPooled = database.configuration.profile == Profile.TransactionPooler
        val isBound = settings.steps.notifiers.isNotEmpty() || mode != MigrationMode.Off
        val reason = "The database is reached through a pooler in transaction mode, which cannot listen or migrate"
        if (isPooled && isBound) throw StartRefusedException(reason)
    }

    private fun notifierOf(steps: List<NotifierBuilder.() -> Unit>): Notifier? {
        if (steps.isEmpty()) return null
        return database.notifier(context.scope) { steps.forEach { step -> step() } }
    }

    private fun exposedOf(steps: List<ExposedBuilder.() -> Unit>): ExposedDatabase? {
        if (steps.isEmpty()) return null
        return database.exposed { steps.forEach { step -> step() } }
    }

    private suspend fun reach() {
        val isMigrating = mode != MigrationMode.Off
        val isNeeded = settings.isConnectedOnStart || settings.coordination != null || isMigrating
        if (!isNeeded) return
        val failures = databases.all.mapNotNull { found -> found.connect().failureOrNull() }
        failures.forEach { failure ->
            throw StartRefusedException("The database could not be reached: ${failure.message}")
        }
    }

    private suspend fun applicationMigrator(owner: Credentials?): Migrator? {
        val described = settings.migrations ?: return null
        val scripts = files?.let { mounted -> Scripts(files = mounted, described = described).source() }
        val found = scripts ?: described.source
        return found?.let { source -> migratorOf(source, owner, described) }
    }

    private fun migratorOf(source: MigrationSource, owner: Credentials?, described: MigrationsConfiguration): Migrator =
        database.migrator(source) {
            described.steps.forEach { step -> step() }
            this.owner = this.owner ?: owner
        }

    private suspend fun migrate(
        migrator: Migrator?,
        outbox: Outbox?,
        tables: CoordinationTables?,
        owner: Credentials?,
    ) {
        val parts = listOf(
            "application" to migrator,
            "outbox" to outbox?.migrator { this.owner = owner },
            "coordination" to tables?.migrator(database = database, owner = owner),
        )
        parts.forEach { (part, found) ->
            if (found != null) schemas.migrated(part = part, migrator = found, mode = mode)
        }
        if (mode == MigrationMode.Migrate) grant(outbox = outbox, tables = tables)
    }

    private suspend fun grant(outbox: Outbox?, tables: CoordinationTables?) {
        if (outbox == null && tables == null) return
        schemas.granted { rights ->
            if (outbox != null) rights.outbox(outbox.configuration.schema)
            if (tables != null) rights.coordination(tables)
        }
    }

    private suspend fun coordinationOf(tables: CoordinationTables): SqlCoordination? {
        val system = databases.system ?: return null
        val isAllowed = settings.coordination?.isAsynchronousAllowed == true
        if (!isAllowed) Standbys(system).refuseAsynchronous()
        return SqlCoordination(
            database = system,
            tables = tables,
            service = context.host.name,
            timeSource = context.timeSource,
            clock = context.clock,
        )
    }
}
