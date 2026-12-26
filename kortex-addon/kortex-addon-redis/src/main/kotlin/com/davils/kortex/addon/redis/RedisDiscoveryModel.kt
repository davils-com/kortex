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
import com.davils.kortex.addon.redis.internal.between
import com.davils.kortex.addon.redis.internal.bounded
import com.davils.kortex.addon.redis.internal.positive
import com.davils.kortex.core.configuration.DurationText
import com.davils.kredis.cluster.ClusterBuilder
import kotlinx.serialization.Serializable
import kotlin.time.Duration

/**
 * How a [RedisModel] finds the nodes of a cluster or the primary behind Sentinel.
 *
 * Immutable and thread-safe.
 *
 * @property refreshInterval how often the nodes are looked up.
 * @property minRefreshInterval the least time between two lookups of a cluster that a redirect asks for, up to
 * [refreshInterval].
 * @property refreshTimeout how long a lookup of a cluster takes at most.
 * @property maxRedirects how many redirects of a cluster a command follows, from 1 to 16.
 * @since 1.0.0
 */
@Serializable
public class RedisDiscoveryModel(
    @Serializable(with = DurationText::class)
    public val refreshInterval: Duration = ClusterBuilder.DEFAULT_REFRESH_INTERVAL,
    @Serializable(with = DurationText::class)
    public val minRefreshInterval: Duration = ClusterBuilder.DEFAULT_MIN_REFRESH_INTERVAL,
    @Serializable(with = DurationText::class)
    public val refreshTimeout: Duration = ClusterBuilder.DEFAULT_REFRESH_TIMEOUT,
    public val maxRedirects: Int = ClusterBuilder.DEFAULT_MAX_REDIRECTS,
) : Validatable {
    private val facts: List<Any?> get() = listOf(refreshInterval, minRefreshInterval, refreshTimeout, maxRedirects)

    /**
     * Requires every value of the discovery to be one the start accepts.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        positive(::refreshInterval, refreshInterval)
        between(property = ::minRefreshInterval, duration = minRefreshInterval, range = Duration.ZERO..refreshInterval)
        positive(::refreshTimeout, refreshTimeout)
        bounded(::maxRedirects, maxRedirects, 1..ClusterBuilder.MAX_REDIRECTS)
    }

    /**
     * Compares the discovery.
     *
     * @param other the other object.
     * @return `true` if [other] is the same discovery.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is RedisDiscoveryModel && facts == other.facts

    /**
     * Hashes the discovery.
     *
     * @return the hash code.
     * @since 1.0.0
     */
    override fun hashCode(): Int = facts.hashCode()

    /**
     * Shows the discovery, never a secret.
     *
     * @return the discovery as text.
     * @since 1.0.0
     */
    override fun toString(): String =
        "RedisDiscoveryModel(refreshInterval=$refreshInterval, minRefreshInterval=$minRefreshInterval, " +
            "refreshTimeout=$refreshTimeout, maxRedirects=$maxRedirects)"
}
