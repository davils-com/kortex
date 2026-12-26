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

package com.davils.kortex.addon.redis

import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.addon.redis.internal.bounded
import com.davils.kortex.addon.redis.internal.positive
import com.davils.kortex.core.configuration.DurationText
import com.davils.kredis.core.Limits
import com.davils.kredis.core.connection.ConnectionBuilder
import com.davils.kredis.core.connection.HeartbeatBuilder
import kotlinx.serialization.Serializable
import kotlin.time.Duration

/**
 * The connections of a [RedisModel].
 *
 * Immutable and thread-safe.
 *
 * @property connectTimeout how long connecting, TLS and the login take together.
 * @property commandTimeout how long the reply to a command is awaited.
 * @property multiplexing how many connections the commands share, from 1 to 64.
 * @property heartbeatInterval how often a quiet connection is asked for a sign of life.
 * @property heartbeatTimeout how long that sign is awaited before the connection counts as broken.
 * @since 1.0.0
 */
@Serializable
public class RedisConnectionModel(
    @Serializable(with = DurationText::class)
    public val connectTimeout: Duration = ConnectionBuilder.DEFAULT_CONNECT_TIMEOUT,
    @Serializable(with = DurationText::class)
    public val commandTimeout: Duration = ConnectionBuilder.DEFAULT_COMMAND_TIMEOUT,
    public val multiplexing: Int = 1,
    @Serializable(with = DurationText::class)
    public val heartbeatInterval: Duration = HeartbeatBuilder.DEFAULT_INTERVAL,
    @Serializable(with = DurationText::class)
    public val heartbeatTimeout: Duration = HeartbeatBuilder.DEFAULT_TIMEOUT,
) : Validatable {
    private val facts: List<Any?>
        get() = listOf(
            connectTimeout,
            commandTimeout,
            multiplexing,
            heartbeatInterval,
            heartbeatTimeout,
        )

    /**
     * Requires every value of the connections to be one the start accepts.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        positive(::connectTimeout, connectTimeout)
        positive(::commandTimeout, commandTimeout)
        bounded(::multiplexing, multiplexing, 1..Limits.MAX_MULTIPLEXING)
        positive(::heartbeatInterval, heartbeatInterval)
        positive(::heartbeatTimeout, heartbeatTimeout)
    }

    /**
     * Compares the connections.
     *
     * @param other the other object.
     * @return `true` if [other] is the same connections.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is RedisConnectionModel && facts == other.facts

    /**
     * Hashes the connections.
     *
     * @return the hash code.
     * @since 1.0.0
     */
    override fun hashCode(): Int = facts.hashCode()

    /**
     * Shows the connections, never a secret.
     *
     * @return the connections as text.
     * @since 1.0.0
     */
    override fun toString(): String =
        "RedisConnectionModel(connectTimeout=$connectTimeout, commandTimeout=$commandTimeout, " +
            "multiplexing=$multiplexing, heartbeatInterval=$heartbeatInterval, " +
            "heartbeatTimeout=$heartbeatTimeout)"
}
