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

package com.davils.kortex.plugin.redis

import com.davils.kortex.core.configuration.DurationText
import com.davils.kredis.core.connection.ConnectionBuilder
import kotlinx.serialization.Serializable
import kotlin.time.Duration

/**
 * The timeouts of the connections of the section `redis`; every one defaults to the default of kredis.
 *
 * ```yaml
 * timeouts:
 *   connect: 5s
 *   command: 2s
 * ```
 *
 * Immutable and thread-safe.
 *
 * @property connect how long opening a connection may take.
 * @property command how long a command may wait for its answer.
 * @since 1.0.0
 */
@Serializable
public class RedisTimeouts(
    @Serializable(with = DurationText::class)
    public val connect: Duration = ConnectionBuilder.DEFAULT_CONNECT_TIMEOUT,
    @Serializable(with = DurationText::class)
    public val command: Duration = ConnectionBuilder.DEFAULT_COMMAND_TIMEOUT,
) {
    private val facts: List<Any?> get() = listOf(connect, command)

    /**
     * Compares the section.
     *
     * @param other the other object.
     * @return `true` if [other] is the same section.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is RedisTimeouts && facts == other.facts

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
    override fun toString(): String = "RedisTimeouts(connect=$connect, command=$command)"
}
