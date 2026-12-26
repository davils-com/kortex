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

import com.davils.kollect.core.health.Impact
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.addon.postgres.internal.PostgresSteps
import com.davils.kortex.addon.postgres.internal.between
import com.davils.kortex.addon.postgres.internal.positive
import com.davils.kortex.core.configuration.TlsRotation
import kotlin.time.Duration

/**
 * The validated configuration of [Postgres]. What `database { }` describes is validated when the service starts.
 *
 * Immutable and thread-safe.
 *
 * @param label the name of the database in the telemetry.
 * @param steps what describes the connections and the parts on them.
 * @property migrations the migrations, or `null` when nothing is migrated.
 * @property outbox the outbox, or `null` when there is none.
 * @property coordination the coordination, or `null` when the database coordinates nothing.
 * @param builder what holds the other values.
 * @since 1.0.0
 */
public class PostgresConfiguration internal constructor(
    private val label: String,
    internal val steps: PostgresSteps,
    public val migrations: MigrationsConfiguration?,
    public val outbox: PostgresOutboxConfiguration?,
    public val coordination: CoordinationConfiguration?,
    builder: PostgresBuilder,
) : Validatable {
    /**
     * Whether the service only starts once it reached the database.
     *
     * @since 1.0.0
     */
    public val isConnectedOnStart: Boolean = builder.isConnectedOnStart

    /**
     * How long the connections in use get to finish when the service stops.
     *
     * @since 1.0.0
     */
    public val drainTimeout: Duration = builder.drainTimeout

    /**
     * The name of the health indicator.
     *
     * @since 1.0.0
     */
    public val indicator: String = builder.indicator

    /**
     * What an unreachable database means for the health of the service.
     *
     * @since 1.0.0
     */
    public val impact: Impact = builder.impact

    /**
     * How the certificates are read again while the service runs, or `null` for never.
     *
     * @since 1.0.0
     */
    public val rotation: TlsRotation? = builder.rotation

    /**
     * Whether the text of a statement joins its span.
     *
     * @since 1.0.0
     */
    public val isStatementTraced: Boolean = builder.isStatementTraced

    /**
     * Whether a failure keeps the message of the server.
     *
     * @since 1.0.0
     */
    public val isDiagnosed: Boolean = builder.isDiagnosed

    /**
     * From which duration a transaction is reported as slow, or `null` for never.
     *
     * @since 1.0.0
     */
    public val slowTransaction: Duration? = builder.slowTransaction

    override fun ValidationScope.validate() {
        if (steps.databases.isEmpty()) fail("must describe the database", ViolationCodes.MISSING_DATABASE)
        if (!indicators.matches(indicator)) fail(::indicator, INDICATOR_MESSAGE, ViolationCodes.INVALID_NAME)
        between(
            property = ::drainTimeout,
            duration = drainTimeout,
            range = Duration.ZERO..PostgresBuilder.MAX_DRAIN_TIMEOUT,
        )
        slowTransaction?.let { limit -> positive(::slowTransaction, limit) }
        val sources = listOfNotNull(migrations?.source, migrations?.mount, outbox, coordination)
        val isIdle = migrations != null && migrations.mode != MigrationMode.Off && sources.isEmpty()
        if (isIdle) fail(::migrations, "must name a source or a mount", ViolationCodes.MISSING_MIGRATIONS)
    }

    override fun toString(): String =
        "PostgresConfiguration($label, migrations=${migrations ?: NONE}, outbox=${outbox ?: NONE}, " +
            "coordination=${coordination ?: NONE}, impact=$impact)"

    private companion object {
        const val NONE: String = "none"
        const val INDICATOR_MESSAGE: String = "must be a lower-case letter, then lower-case letters, digits, _ and -"
        val indicators: Regex = Regex("[a-z][a-z0-9_-]{0,62}")
    }
}
