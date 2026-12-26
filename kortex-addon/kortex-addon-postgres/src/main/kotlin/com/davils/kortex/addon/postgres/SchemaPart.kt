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

import com.davils.kostgres.core.name.Identifier
import com.davils.kostgres.migration.MigrationSource

private const val HISTORY: String = "_history"

/**
 * A schema an addon keeps for itself in the database of a service, next to the tables of the application, which
 * [PostgresSession.migrate] creates.
 *
 * The addon owns the whole schema: its migrations have a history of their own, `<schema>_history`, so that they never
 * meet the versions of the application or of another addon. The scripts create tables with the name of the schema and
 * grant nothing; what the service may do is told by [rights], because its account is no part of a script.
 *
 * Immutable and thread-safe.
 *
 * @property name what the schema is for, such as `accounts`, as events and refusals show it.
 * @property schema the schema; it is created when it is missing.
 * @property source the migrations.
 * @param rights what the account of the service may do, by table; nothing beyond it is granted.
 * @throws IllegalArgumentException if [name] is blank.
 * @since 1.0.0
 */
public class SchemaPart(
    public val name: String,
    public val schema: Identifier,
    public val source: MigrationSource,
    rights: Map<Identifier, Set<TableRight>>,
) {
    /**
     * What the account of the service may do, by table.
     *
     * @since 1.0.0
     */
    public val rights: Map<Identifier, Set<TableRight>> = rights.mapValues { (_, granted) -> granted.toSet() }

    internal val history: Identifier get() = Identifier(schema.value + HISTORY)

    init {
        require(name.isNotBlank()) { "The part of a schema needs a name" }
    }

    /**
     * Shows the name and the schema.
     *
     * @return the part as text.
     * @since 1.0.0
     */
    override fun toString(): String = "SchemaPart($name, ${schema.value})"
}
