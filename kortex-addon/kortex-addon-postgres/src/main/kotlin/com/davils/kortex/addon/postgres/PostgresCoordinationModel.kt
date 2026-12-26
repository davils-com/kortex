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
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * The coordination of the instances of a service in the database of a [PostgresModel].
 *
 * Immutable and thread-safe.
 *
 * @property isEnabled whether the database coordinates the instances of the service.
 * @property schema the schema of its tables.
 * @property isAsynchronousAllowed whether standbys may follow asynchronously, so that a failover can lose the last
 * leases and claims.
 * @since 1.0.0
 */
@Serializable
public class PostgresCoordinationModel(
    @SerialName("enabled")
    public val isEnabled: Boolean = false,
    public val schema: String = CoordinationBuilder.DEFAULT_SCHEMA,
    @SerialName("allowAsynchronousReplication")
    public val isAsynchronousAllowed: Boolean = false,
) : Validatable {
    private val facts: List<Any?> get() = listOf(isEnabled, schema, isAsynchronousAllowed)

    /**
     * Requires every value of the coordination to be one the start accepts.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        identifier(::schema, schema)
    }

    /**
     * Compares the coordination.
     *
     * @param other the other object.
     * @return `true` if [other] is the same coordination.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is PostgresCoordinationModel && facts == other.facts

    /**
     * Hashes the coordination.
     *
     * @return the hash code.
     * @since 1.0.0
     */
    override fun hashCode(): Int = facts.hashCode()

    /**
     * Shows the coordination, never a secret.
     *
     * @return the coordination as text.
     * @since 1.0.0
     */
    override fun toString(): String = "PostgresCoordinationModel(isEnabled=$isEnabled, schema=${shown(schema)}, " +
        "isAsynchronousAllowed=$isAsynchronousAllowed)"
}
