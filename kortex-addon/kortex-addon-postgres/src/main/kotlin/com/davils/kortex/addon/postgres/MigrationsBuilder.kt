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

import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.kostgres.migration.MigrationSource
import com.davils.kostgres.migration.MigratorBuilder

/**
 * Describes the migrations of the database; every value has a default.
 *
 * Not thread-safe: a description is written in one place.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class MigrationsBuilder internal constructor() : ValidatingBuilder<MigrationsConfiguration>() {
    private val steps: MutableList<MigratorBuilder.() -> Unit> = mutableListOf()

    override val subject: String get() = "migrations"

    /**
     * What happens to the schema when the service starts; [MigrationMode.Migrate] by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var mode: MigrationMode = MigrationMode.Migrate
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The migrations of the application from its code, such as those of
     * [inMemory][com.davils.kostgres.migration.inMemory] or [classpath][com.davils.kostgres.migration.classpath];
     * `null`, the default, for none.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var source: MigrationSource? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The mount of the addon `FileSystem` with the scripts of the application, each named
     * `V<version>__<description>.sql`; `null`, the default, for none.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var mount: String? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The directory of the scripts below [mount]; the root of the mount by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var directory: String = ""
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Describes how the scripts of the application run, such as their schema and their timeouts; the owner is that of
     * [PostgresBuilder.owner].
     *
     * @param block the description, as kostgres takes it.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun migrator(block: MigratorBuilder.() -> Unit) {
        checkOpen()
        steps += block
    }

    override fun assemble(): MigrationsConfiguration = MigrationsConfiguration(
        mode = mode,
        source = source,
        mount = mount,
        directory = directory,
        steps = steps,
    )
}
