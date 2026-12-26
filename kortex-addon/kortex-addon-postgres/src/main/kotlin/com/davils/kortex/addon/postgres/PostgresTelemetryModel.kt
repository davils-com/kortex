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
import com.davils.kortex.addon.postgres.internal.positive
import com.davils.kortex.core.configuration.DurationText
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.time.Duration

/**
 * What a [PostgresModel] tells about its statements. None of it holds a parameter.
 *
 * Immutable and thread-safe.
 *
 * @property isStatementTraced whether the text of a statement joins its span, with placeholders for its parameters.
 * @property isDiagnosed whether a failure keeps the message of the server, which can quote data.
 * @property slowTransaction from which duration a transaction is reported as slow, or `null` for never.
 * @since 1.0.0
 */
@Serializable
public class PostgresTelemetryModel(
    @SerialName("traceStatements")
    public val isStatementTraced: Boolean = false,
    @SerialName("diagnostics")
    public val isDiagnosed: Boolean = false,
    @Serializable(with = DurationText::class)
    public val slowTransaction: Duration? = null,
) : Validatable {
    private val facts: List<Any?> get() = listOf(isStatementTraced, isDiagnosed, slowTransaction)

    /**
     * Requires every value of the telemetry to be one the start accepts.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        slowTransaction?.let { limit -> positive(::slowTransaction, limit) }
    }

    /**
     * Compares the telemetry.
     *
     * @param other the other object.
     * @return `true` if [other] is the same telemetry.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is PostgresTelemetryModel && facts == other.facts

    /**
     * Hashes the telemetry.
     *
     * @return the hash code.
     * @since 1.0.0
     */
    override fun hashCode(): Int = facts.hashCode()

    /**
     * Shows the telemetry, never a secret.
     *
     * @return the telemetry as text.
     * @since 1.0.0
     */
    override fun toString(): String =
        "PostgresTelemetryModel(isStatementTraced=$isStatementTraced, isDiagnosed=$isDiagnosed, " +
            "slowTransaction=${slowTransaction ?: "none"})"
}
