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

package com.davils.kortex.addon.postgres

import com.davils.kortex.addon.postgres.internal.Schemas
import com.davils.kostgres.core.Database
import com.davils.kostgres.exposed.ExposedDatabase
import com.davils.kostgres.migration.Migrator
import com.davils.kostgres.notification.Notifier
import com.davils.kostgres.outbox.Outbox

/**
 * An open database of a service, the instance of the addon [Postgres]. The addon closes everything in it when it stops,
 * so nothing of it is closed by hand.
 *
 * Thread-safe.
 *
 * @property database the database: its transactions, reads, locks and leaders.
 * @property migrator the migrations of the application, or `null` when it has none.
 * @property notifier the notifications, or `null` when they are switched off.
 * @property outbox the outbox, or `null` when it is switched off. A message is enqueued in the transaction that changes
 * the data it tells about.
 * @property exposed the queries with Exposed, or `null` when they are switched off.
 * @since 1.0.0
 */
public class PostgresSession internal constructor(
    public val database: Database,
    public val migrator: Migrator?,
    public val notifier: Notifier?,
    public val outbox: Outbox?,
    public val exposed: ExposedDatabase?,
    private val schemas: Schemas,
) {
    /**
     * Creates or checks the schema of another addon, as the addon does with the schemas of the outbox and the
     * coordination. The addon that owns [part] calls it in its `start`, after it required [Postgres].
     *
     * The migrations run as the owner of [PostgresBuilder.owner], when one is named, and the account of the service
     * gets the rights of [part] afterwards; without an owner the service creates the schema itself and may do
     * everything with it. One instance migrates while the others wait.
     *
     * @param part the schema.
     * @param mode whether the migrations run, are only checked or are left alone.
     * @throws com.davils.kortex.core.extension.StartRefusedException if the database cannot be reached, a migration
     * fails, is pending although nothing may run, or was changed after it ran.
     * @since 1.0.0
     */
    public suspend fun migrate(part: SchemaPart, mode: MigrationMode = MigrationMode.Migrate) {
        schemas.migrate(part, mode)
    }

    /**
     * Shows the name of the database and what is switched on.
     *
     * @return the session as text.
     * @since 1.0.0
     */
    override fun toString(): String =
        "PostgresSession(${database.configuration.name}, hasNotifier=${notifier != null}, " +
            "hasOutbox=${outbox != null}, hasExposed=${exposed != null})"
}
