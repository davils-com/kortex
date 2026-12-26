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
import com.davils.kortex.addon.postgres.internal.identifier
import com.davils.kortex.addon.postgres.internal.shown

/**
 * The validated description of the coordination in [Postgres].
 *
 * Immutable and thread-safe.
 *
 * @property schema the schema of the tables.
 * @property isAsynchronousAllowed whether standbys may follow the primary asynchronously.
 * @since 1.0.0
 */
public class CoordinationConfiguration internal constructor(
    public val schema: String,
    public val isAsynchronousAllowed: Boolean,
) : Validatable {
    override fun ValidationScope.validate() {
        identifier(::schema, schema)
    }

    override fun toString(): String =
        "CoordinationConfiguration(schema=${shown(schema)}, isAsynchronousAllowed=$isAsynchronousAllowed)"
}
