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

package com.davils.kortex.plugin.redis

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.text.SafeText
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kredis.core.endpoint.EndpointBuilder
import kotlinx.serialization.Serializable

private const val DEFAULT_PORT: Int = 6379
private const val MAX_PORT: Int = 65_535

/**
 * The server of the section `redis` and the database the service uses on it.
 *
 * ```yaml
 * endpoint:
 *   host: cache.internal
 *   database: 2
 * ```
 *
 * Immutable and thread-safe.
 *
 * @property host the host of the server.
 * @property port the port of the server, 6379 by default.
 * @property database the number of the database, 0 by default.
 * @since 1.0.0
 */
@Serializable
public class RedisEndpoint(
    public val host: String = EndpointBuilder.DEFAULT_HOST,
    public val port: Int = DEFAULT_PORT,
    public val database: Int = 0,
) : Validatable {
    private val facts: List<Any?> get() = listOf(host, port, database)

    /**
     * Requires a host, a port and a database that is not negative.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        if (host.isBlank()) fail(::host, "must name the server", ViolationCodes.MISSING_HOST)
        if (port !in 1..MAX_PORT) fail(::port, "must be a port from 1 to $MAX_PORT", ViolationCodes.INVALID_PORT)
        if (database < 0) fail(::database, "must not be negative", ViolationCodes.INVALID_DATABASE)
    }

    /**
     * Compares the section.
     *
     * @param other the other object.
     * @return `true` if [other] is the same section.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is RedisEndpoint && facts == other.facts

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
    override fun toString(): String = "RedisEndpoint(host=${SafeText.quoted(host)}, port=$port, database=$database)"
}
