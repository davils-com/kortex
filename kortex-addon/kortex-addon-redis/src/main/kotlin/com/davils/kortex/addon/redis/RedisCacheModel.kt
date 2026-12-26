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
import com.davils.kredis.cache.Limits
import com.davils.kredis.cache.NearCacheBuilder
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.time.Duration

/**
 * A cache of a [RedisModel].
 *
 * Immutable and thread-safe.
 *
 * @property isNear whether the service also keeps the entries in its own memory, which Redis invalidates when one
 * changes.
 * @property nearEntries the most entries in the memory of the service, up to 10000000.
 * @property nearLifetime how long an entry stays in the memory of the service at most.
 * @since 1.0.0
 */
@Serializable
public class RedisCacheModel(
    @SerialName("near")
    public val isNear: Boolean = false,
    public val nearEntries: Int = NearCacheBuilder.DEFAULT_MAX_ENTRIES,
    @Serializable(with = DurationText::class)
    public val nearLifetime: Duration = NearCacheBuilder.DEFAULT_LIFETIME,
) : Validatable {
    private val facts: List<Any?> get() = listOf(isNear, nearEntries, nearLifetime)

    /**
     * Requires every value of the cache to be one the start accepts.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        bounded(::nearEntries, nearEntries, 1..Limits.MAX_ENTRIES)
        positive(::nearLifetime, nearLifetime)
    }

    /**
     * Compares the cache.
     *
     * @param other the other object.
     * @return `true` if [other] is the same cache.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is RedisCacheModel && facts == other.facts

    /**
     * Hashes the cache.
     *
     * @return the hash code.
     * @since 1.0.0
     */
    override fun hashCode(): Int = facts.hashCode()

    /**
     * Shows the cache, never a secret.
     *
     * @return the cache as text.
     * @since 1.0.0
     */
    override fun toString(): String =
        "RedisCacheModel(isNear=$isNear, nearEntries=$nearEntries, nearLifetime=$nearLifetime)"
}
