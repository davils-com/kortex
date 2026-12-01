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

package com.davils.kortex.plugin.postgres

import com.davils.kollect.core.health.Impact
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kore.core.validation.violation.ViolationCode
import com.davils.kostgres.core.DatabaseBuilder
import kotlin.time.Duration

/**
 * The database of a service, as [PostgresBuilder] describes it.
 *
 * Immutable and thread-safe.
 *
 * @property isConnectedOnStart whether the start reaches the primary once.
 * @property drainTimeout how long the shutdown lets transactions finish.
 * @property indicator the name of the health indicator.
 * @property impact how far the database pulls readiness down.
 * @since 1.0.0
 */
public class PostgresConfiguration internal constructor(
    private val database: (DatabaseBuilder.() -> Unit)?,
    private val isDescribedTwice: Boolean,
    public val isConnectedOnStart: Boolean,
    public val drainTimeout: Duration,
    public val indicator: String,
    public val impact: Impact,
) : Validatable {
    internal val description: DatabaseBuilder.() -> Unit
        get() = checkNotNull(database) { "Only a valid configuration is handed out" }

    override fun ValidationScope.validate() {
        if (database == null) fail(::database, "is required", ViolationCodes.MISSING_DATABASE)
        if (isDescribedTwice) fail(::database, "is described more than once", ViolationCode.DUPLICATE)
        val isDrainValid = drainTimeout.isPositive() && drainTimeout <= PostgresBuilder.MAX_DRAIN_TIMEOUT
        if (!isDrainValid) fail(::drainTimeout, DRAIN_MESSAGE, ViolationCodes.INVALID_DURATION)
        if (names.matches(indicator)) return
        fail(::indicator, NAME_MESSAGE, ViolationCodes.INVALID_NAME)
    }

    override fun toString(): String = "PostgresConfiguration(indicator=$indicator, impact=$impact)"

    private companion object {
        private const val DRAIN_MESSAGE: String = "must be positive and at most five minutes"
        private const val NAME_MESSAGE: String = "must be a lower-case letter, then lower-case letters, digits and _"
        private val names: Regex = Regex("[a-z][a-z0-9_]{0,62}")
    }
}
