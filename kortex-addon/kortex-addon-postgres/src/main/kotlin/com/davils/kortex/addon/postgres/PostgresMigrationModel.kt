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

import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.addon.postgres.internal.DEFAULT_HISTORY
import com.davils.kortex.addon.postgres.internal.directory
import com.davils.kortex.addon.postgres.internal.identifier
import com.davils.kortex.addon.postgres.internal.mount
import com.davils.kortex.addon.postgres.internal.positive
import com.davils.kortex.addon.postgres.internal.shorter
import com.davils.kortex.addon.postgres.internal.shown
import com.davils.kortex.core.configuration.DurationText
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * The migrations of a [PostgresModel].
 *
 * Immutable and thread-safe.
 *
 * @property mode what happens to the schema when the service starts.
 * @property mount the mount of the addon `FileSystem` with the scripts, or `null` when the application declares its
 * migrations in code.
 * @property directory the directory of the scripts below [mount].
 * @property schema the schema the scripts work in, or `null` for that of the connection.
 * @property table the table with the history of the migrations.
 * @property isSchemaCreated whether [schema] is created when it is missing.
 * @property statementTimeout how long a script runs.
 * @property lockTimeout how long a script waits for a lock, shorter than [statementTimeout].
 * @since 1.0.0
 */
@Serializable
public class PostgresMigrationModel(
    public val mode: MigrationMode = MigrationMode.Off,
    public val mount: String? = null,
    public val directory: String = "",
    public val schema: String? = null,
    public val table: String = DEFAULT_HISTORY,
    @SerialName("createSchema")
    public val isSchemaCreated: Boolean = false,
    @Serializable(with = DurationText::class)
    public val statementTimeout: Duration = 30.minutes,
    @Serializable(with = DurationText::class)
    public val lockTimeout: Duration = 10.seconds,
) : Validatable {
    private val facts: List<Any?>
        get() = listOf(
            mode,
            mount,
            directory,
            schema,
            table,
            isSchemaCreated,
            statementTimeout,
            lockTimeout,
        )

    /**
     * Requires every value of the migrations to be one the start accepts.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        mount(::mount, mount)
        directory(::directory, directory)
        identifier(::schema, schema)
        identifier(::table, table)
        positive(::statementTimeout, statementTimeout)
        positive(::lockTimeout, lockTimeout)
        shorter(property = ::lockTimeout, duration = lockTimeout, other = ::statementTimeout, limit = statementTimeout)
    }

    /**
     * Compares the migrations.
     *
     * @param other the other object.
     * @return `true` if [other] is the same migrations.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is PostgresMigrationModel && facts == other.facts

    /**
     * Hashes the migrations.
     *
     * @return the hash code.
     * @since 1.0.0
     */
    override fun hashCode(): Int = facts.hashCode()

    /**
     * Shows the migrations, never a secret.
     *
     * @return the migrations as text.
     * @since 1.0.0
     */
    override fun toString(): String =
        "PostgresMigrationModel(mode=$mode, mount=${shown(mount)}, directory=${shown(directory)}, " +
            "schema=${shown(schema)}, table=${shown(table)}, isSchemaCreated=$isSchemaCreated, " +
            "statementTimeout=$statementTimeout, lockTimeout=$lockTimeout)"
}
