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

import com.davils.kortex.core.configuration.DurationText
import com.davils.kostgres.core.connection.ConnectionBuilder
import kotlinx.serialization.Serializable
import kotlin.time.Duration

/**
 * The timeouts of the connections of the section `postgres`; every one defaults to the default of kostgres.
 *
 * ```yaml
 * timeouts:
 *   connect: 5s
 *   socket: 2m
 * ```
 *
 * Immutable and thread-safe.
 *
 * @property connect how long opening a connection may take.
 * @property login how long the login after opening may take.
 * @property socket how long a connection may wait for an answer.
 * @since 1.0.0
 */
@Serializable
public class PostgresTimeouts(
    @Serializable(with = DurationText::class)
    public val connect: Duration = ConnectionBuilder.DEFAULT_CONNECT_TIMEOUT,
    @Serializable(with = DurationText::class)
    public val login: Duration = ConnectionBuilder.DEFAULT_LOGIN_TIMEOUT,
    @Serializable(with = DurationText::class)
    public val socket: Duration = ConnectionBuilder.DEFAULT_SOCKET_TIMEOUT,
) {
    private val facts: List<Any?> get() = listOf(connect, login, socket)

    /**
     * Compares the section.
     *
     * @param other the other object.
     * @return `true` if [other] is the same section.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is PostgresTimeouts && facts == other.facts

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
    override fun toString(): String = "PostgresTimeouts(connect=$connect, login=$login, socket=$socket)"
}
