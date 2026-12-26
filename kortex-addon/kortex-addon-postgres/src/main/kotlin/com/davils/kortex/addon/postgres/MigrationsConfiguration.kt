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

package com.davils.kortex.addon.postgres

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.addon.postgres.internal.directory
import com.davils.kortex.addon.postgres.internal.mount
import com.davils.kortex.addon.postgres.internal.shown
import com.davils.kostgres.migration.MigrationSource
import com.davils.kostgres.migration.MigratorBuilder

/**
 * The validated description of the migrations of [Postgres].
 *
 * Immutable and thread-safe.
 *
 * @property mode what happens to the schema when the service starts.
 * @property source the migrations of the application from its code, or `null` for none.
 * @property mount the mount with the scripts of the application, or `null` for none.
 * @property directory the directory of the scripts below [mount].
 * @since 1.0.0
 */
public class MigrationsConfiguration internal constructor(
    public val mode: MigrationMode,
    public val source: MigrationSource?,
    public val mount: String?,
    public val directory: String,
    steps: List<MigratorBuilder.() -> Unit>,
) : Validatable {
    internal val steps: List<MigratorBuilder.() -> Unit> = steps.immutableList()

    override fun ValidationScope.validate() {
        mount(::mount, mount)
        directory(::directory, directory)
        val isAmbiguous = source != null && mount != null
        if (isAmbiguous) fail(::mount, "cannot be set next to source", ViolationCodes.AMBIGUOUS_MIGRATIONS)
    }

    override fun toString(): String =
        "MigrationsConfiguration(mode=$mode, mount=${shown(mount)}, directory=${shown(directory)})"
}
