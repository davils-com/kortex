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
import com.davils.kostgres.core.pool.PoolBuilder
import kotlinx.serialization.Serializable
import kotlin.time.Duration

/**
 * The pool of the section `postgres`; every value defaults to the default of kostgres, which checks its range and its
 * consistency with the other timeouts when the plugin starts.
 *
 * ```yaml
 * pool:
 *   maxSize: 20
 *   borrowTimeout: 10s
 * ```
 *
 * Immutable and thread-safe.
 *
 * @property maxSize the most connections of the pool.
 * @property minIdle the fewest idle connections, or `null` for as many as [maxSize].
 * @property borrowTimeout how long a caller waits for a connection.
 * @property maxLifetime how long a connection lives at most.
 * @property idleTimeout how long an idle connection above [minIdle] is kept.
 * @since 1.0.0
 */
@Serializable
public class PostgresPool(
    public val maxSize: Int = PoolBuilder.DEFAULT_MAX_SIZE,
    public val minIdle: Int? = null,
    @Serializable(with = DurationText::class)
    public val borrowTimeout: Duration = PoolBuilder.DEFAULT_BORROW_TIMEOUT,
    @Serializable(with = DurationText::class)
    public val maxLifetime: Duration = PoolBuilder.DEFAULT_MAX_LIFETIME,
    @Serializable(with = DurationText::class)
    public val idleTimeout: Duration = PoolBuilder.DEFAULT_IDLE_TIMEOUT,
) {
    private val facts: List<Any?> get() = listOf(maxSize, minIdle, borrowTimeout, maxLifetime, idleTimeout)

    /**
     * Compares the section.
     *
     * @param other the other object.
     * @return `true` if [other] is the same section.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is PostgresPool && facts == other.facts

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
    override fun toString(): String =
        "PostgresPool(maxSize=$maxSize, minIdle=${minIdle ?: "none"}, borrowTimeout=$borrowTimeout, " +
            "maxLifetime=$maxLifetime, idleTimeout=$idleTimeout)"
}
