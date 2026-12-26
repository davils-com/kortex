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
import com.davils.kortex.addon.postgres.internal.DEFAULT_PORT
import com.davils.kortex.addon.postgres.internal.MAX_PORT
import com.davils.kortex.addon.postgres.internal.bounded
import com.davils.kortex.addon.postgres.internal.database
import com.davils.kortex.addon.postgres.internal.host
import com.davils.kortex.addon.postgres.internal.identifier
import com.davils.kortex.addon.postgres.internal.servers
import com.davils.kortex.addon.postgres.internal.shown
import com.davils.kortex.addon.postgres.internal.wholeSeconds
import com.davils.kortex.core.configuration.DurationText
import com.davils.kostgres.core.Limits
import com.davils.kostgres.core.endpoint.EndpointBuilder
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlin.time.Duration

/**
 * Where the database of a [PostgresModel] is.
 *
 * Immutable and thread-safe.
 *
 * @property host the host name or the address of the server.
 * @property port the port of every server.
 * @property database the name of the database.
 * @property schema the schema every connection works in, or `null` for the search path of the role.
 * @param failoverHosts the further servers of a cluster, on the same port, of which the primary is found again after a
 * failover.
 * @property hostRecheck how long the state of a server is trusted before it is checked again, in whole seconds.
 * @since 1.0.0
 */
@Serializable
public class PostgresEndpointModel(
    public val host: String = EndpointBuilder.DEFAULT_HOST,
    public val port: Int = DEFAULT_PORT,
    public val database: String = "",
    public val schema: String? = null,
    @SerialName("failover")
    private val failoverHosts: List<String> = emptyList(),
    @Serializable(with = DurationText::class)
    public val hostRecheck: Duration = EndpointBuilder.DEFAULT_HOST_RECHECK,
) : Validatable {
    /**
     * The further servers of a cluster, on the same port, of which the primary is found again after a failover.
     *
     * @since 1.0.0
     */
    @Transient
    public val failover: List<String> = failoverHosts.immutableList()

    private val facts: List<Any?> get() = listOf(host, port, database, schema, failoverHosts, hostRecheck)

    /**
     * Requires every value of the endpoint to be one the start accepts.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        host(::host, host)
        bounded(::port, port, 1..MAX_PORT)
        database(::database, database)
        identifier(::schema, schema)
        servers(property = ::failover, hosts = failover + host, most = Limits.MAX_HOSTS)
        wholeSeconds(::hostRecheck, hostRecheck)
    }

    /**
     * Compares the endpoint.
     *
     * @param other the other object.
     * @return `true` if [other] is the same endpoint.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is PostgresEndpointModel && facts == other.facts

    /**
     * Hashes the endpoint.
     *
     * @return the hash code.
     * @since 1.0.0
     */
    override fun hashCode(): Int = facts.hashCode()

    /**
     * Shows the endpoint, never a secret.
     *
     * @return the endpoint as text.
     * @since 1.0.0
     */
    override fun toString(): String =
        "PostgresEndpointModel(host=${shown(host)}, port=$port, database=${shown(database)}, " +
            "schema=${shown(schema)}, failover=${shown(failover)}, hostRecheck=$hostRecheck)"
}
