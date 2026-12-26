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
import com.davils.kortex.addon.postgres.internal.atLeast
import com.davils.kortex.addon.postgres.internal.bounded
import com.davils.kortex.addon.postgres.internal.shorter
import com.davils.kortex.core.configuration.DurationText
import com.davils.kostgres.core.Limits
import com.davils.kostgres.core.pool.PoolBuilder
import kotlinx.serialization.Serializable
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * The pool of connections of a [PostgresModel].
 *
 * Immutable and thread-safe.
 *
 * @property maxSize the most connections, from 1 to 1024.
 * @property minIdle how many idle connections are kept, or `null` for as many as [maxSize].
 * @property borrowTimeout how long a transaction waits for a connection, at least 250 milliseconds.
 * @property validationTimeout how long the check of a connection takes at most, shorter than [borrowTimeout].
 * @property maxLifetime how old a connection becomes, at least 30 seconds.
 * @property idleTimeout how long a connection above [minIdle] stays idle, at least 10 seconds.
 * @property keepalive how often an idle connection is checked, at least 30 seconds and shorter than [maxLifetime].
 * @property leakDetection after which time a connection that was not given back is reported, at least 2 seconds, or
 * `null` for never.
 * @since 1.0.0
 */
@Serializable
public class PostgresPoolModel(
    public val maxSize: Int = PoolBuilder.DEFAULT_MAX_SIZE,
    public val minIdle: Int? = null,
    @Serializable(with = DurationText::class)
    public val borrowTimeout: Duration = PoolBuilder.DEFAULT_BORROW_TIMEOUT,
    @Serializable(with = DurationText::class)
    public val validationTimeout: Duration = PoolBuilder.DEFAULT_VALIDATION_TIMEOUT,
    @Serializable(with = DurationText::class)
    public val maxLifetime: Duration = PoolBuilder.DEFAULT_MAX_LIFETIME,
    @Serializable(with = DurationText::class)
    public val idleTimeout: Duration = PoolBuilder.DEFAULT_IDLE_TIMEOUT,
    @Serializable(with = DurationText::class)
    public val keepalive: Duration = PoolBuilder.DEFAULT_KEEPALIVE,
    @Serializable(with = DurationText::class)
    public val leakDetection: Duration? = null,
) : Validatable {
    private val facts: List<Any?>
        get() = listOf(
            maxSize,
            minIdle,
            borrowTimeout,
            validationTimeout,
            maxLifetime,
            idleTimeout,
            keepalive,
            leakDetection,
        )

    /**
     * Requires every value of the pool to be one the start accepts.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        bounded(::maxSize, maxSize, 1..Limits.MAX_POOL_SIZE)
        minIdle?.let { count -> bounded(::minIdle, count, 0..maxSize) }
        atLeast(property = ::borrowTimeout, duration = borrowTimeout, minimum = 250.milliseconds)
        atLeast(property = ::validationTimeout, duration = validationTimeout, minimum = 250.milliseconds)
        shorter(
            property = ::validationTimeout,
            duration = validationTimeout,
            other = ::borrowTimeout,
            limit = borrowTimeout,
        )
        atLeast(property = ::maxLifetime, duration = maxLifetime, minimum = 30.seconds)
        atLeast(property = ::idleTimeout, duration = idleTimeout, minimum = 10.seconds)
        atLeast(property = ::keepalive, duration = keepalive, minimum = 30.seconds)
        shorter(property = ::keepalive, duration = keepalive, other = ::maxLifetime, limit = maxLifetime)
        leakDetection?.let { limit -> atLeast(property = ::leakDetection, duration = limit, minimum = 2.seconds) }
    }

    /**
     * Compares the pool.
     *
     * @param other the other object.
     * @return `true` if [other] is the same pool.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is PostgresPoolModel && facts == other.facts

    /**
     * Hashes the pool.
     *
     * @return the hash code.
     * @since 1.0.0
     */
    override fun hashCode(): Int = facts.hashCode()

    /**
     * Shows the pool, never a secret.
     *
     * @return the pool as text.
     * @since 1.0.0
     */
    override fun toString(): String =
        "PostgresPoolModel(maxSize=$maxSize, minIdle=${minIdle ?: "none"}, borrowTimeout=$borrowTimeout, " +
            "validationTimeout=$validationTimeout, maxLifetime=$maxLifetime, idleTimeout=$idleTimeout, " +
            "keepalive=$keepalive, leakDetection=${leakDetection ?: "none"})"
}
