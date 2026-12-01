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

package com.davils.kortex.plugin.postgres

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.text.SafeText
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kostgres.core.endpoint.EndpointBuilder
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

private const val DEFAULT_PORT: Int = 5432
private const val MAX_PORT: Int = 65_535

/**
 * The servers of the section `postgres`: the primary, its database and the hosts tried after it.
 *
 * ```yaml
 * endpoint:
 *   host: db.internal
 *   database: orders
 *   failover: [db-standby.internal]
 * ```
 *
 * Immutable and thread-safe.
 *
 * @property host the host of the primary.
 * @property port the port of the primary and of every failover host, 5432 by default.
 * @property database the database; required.
 * @param failoverHosts the hosts tried after the primary, written as `failover`.
 * @since 1.0.0
 */
@Serializable
public class PostgresEndpoint(
    public val host: String = EndpointBuilder.DEFAULT_HOST,
    public val port: Int = DEFAULT_PORT,
    public val database: String = "",
    @SerialName("failover")
    private val failoverHosts: List<String> = emptyList(),
) : Validatable {
    /**
     * The hosts tried after the primary, in their order, on the same port.
     *
     * @since 1.0.0
     */
    @Transient
    public val failover: List<String> = failoverHosts.immutableList()

    private val facts: List<Any?> get() = listOf(host, port, database, failoverHosts)

    /**
     * Requires a database, a port and failover hosts that name something.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        if (database.isBlank()) fail(::database, "must name the database", ViolationCodes.MISSING_DATABASE_NAME)
        if (port !in 1..MAX_PORT) fail(::port, "must be a port from 1 to $MAX_PORT", ViolationCodes.INVALID_PORT)
        val isNamed = failover.none(String::isBlank)
        if (!isNamed) fail(::failover, "must name every host", ViolationCodes.INVALID_FAILOVER)
    }

    /**
     * Compares the section.
     *
     * @param other the other object.
     * @return `true` if [other] is the same section.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is PostgresEndpoint && facts == other.facts

    /**
     * Hashes the section.
     *
     * @return the hash code.
     * @since 1.0.0
     */
    override fun hashCode(): Int = facts.hashCode()

    /**
     * Shows the section.
     *
     * @return the section as text.
     * @since 1.0.0
     */
    override fun toString(): String {
        val shownFailover = failover.joinToString(prefix = "[", postfix = "]") { name -> SafeText.quoted(name) }
        return "PostgresEndpoint(host=${SafeText.quoted(host)}, port=$port, database=${SafeText.quoted(database)}, " +
            "failover=$shownFailover)"
    }
}
