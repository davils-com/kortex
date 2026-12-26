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
import com.davils.kredis.core.pool.PoolBuilder
import kotlinx.serialization.Serializable
import kotlin.time.Duration

/**
 * The pool of connections of a [RedisModel], which serves transactions and blocking commands; the other commands share
 * the multiplexed connections.
 *
 * Immutable and thread-safe.
 *
 * @property maxSize the most connections, from 1 to 1024.
 * @property minIdle how many idle connections are kept, up to [maxSize].
 * @property borrowTimeout how long a call waits for a connection.
 * @property maxAge how old a connection becomes.
 * @property maxIdle how long a connection stays idle.
 * @since 1.0.0
 */
@Serializable
public class RedisPoolModel(
    public val maxSize: Int = PoolBuilder.DEFAULT_MAX_SIZE,
    public val minIdle: Int = 0,
    @Serializable(with = DurationText::class)
    public val borrowTimeout: Duration = PoolBuilder.DEFAULT_BORROW_TIMEOUT,
    @Serializable(with = DurationText::class)
    public val maxAge: Duration = PoolBuilder.DEFAULT_MAX_AGE,
    @Serializable(with = DurationText::class)
    public val maxIdle: Duration = PoolBuilder.DEFAULT_MAX_IDLE,
) : Validatable {
    private val facts: List<Any?> get() = listOf(maxSize, minIdle, borrowTimeout, maxAge, maxIdle)

    /**
     * Requires every value of the pool to be one the start accepts.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        bounded(::maxSize, maxSize, 1..Limits.MAX_POOL_SIZE)
        bounded(::minIdle, minIdle, 0..maxSize)
        positive(::borrowTimeout, borrowTimeout)
        positive(::maxAge, maxAge)
        positive(::maxIdle, maxIdle)
    }

    /**
     * Compares the pool.
     *
     * @param other the other object.
     * @return `true` if [other] is the same pool.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is RedisPoolModel && facts == other.facts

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
        "RedisPoolModel(maxSize=$maxSize, minIdle=$minIdle, borrowTimeout=$borrowTimeout, maxAge=$maxAge, " +
            "maxIdle=$maxIdle)"
}
