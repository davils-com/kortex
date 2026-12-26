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

import com.davils.kollect.core.health.Impact
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.addon.redis.internal.RedisSteps
import com.davils.kortex.addon.redis.internal.between
import com.davils.kortex.addon.redis.internal.isCacheName
import com.davils.kortex.core.configuration.TlsRotation
import kotlin.time.Duration

/**
 * The validated configuration of [Redis]. What `client { }` and the other blocks describe is validated when the service
 * starts.
 *
 * Immutable and thread-safe.
 *
 * @param label the name of the Redis in the telemetry.
 * @param steps what describes the connections and the parts on them.
 * @param builder what holds the other values.
 * @since 1.0.0
 */
public class RedisConfiguration internal constructor(
    private val label: String,
    internal val steps: RedisSteps,
    builder: RedisBuilder,
) : Validatable {
    /**
     * How the servers belong together.
     *
     * @since 1.0.0
     */
    public val topology: RedisTopology = topologyOf(steps)

    /**
     * Whether the service only starts once it reached Redis.
     *
     * @since 1.0.0
     */
    public val isConnectedOnStart: Boolean = builder.isConnectedOnStart

    /**
     * How long the calls in flight get to finish when the service stops.
     *
     * @since 1.0.0
     */
    public val drainTimeout: Duration = builder.drainTimeout

    /**
     * The name of the health indicator.
     *
     * @since 1.0.0
     */
    public val indicator: String = builder.indicator

    /**
     * What an unreachable Redis means for the health of the service.
     *
     * @since 1.0.0
     */
    public val impact: Impact = builder.impact

    /**
     * How the certificates are read again while the service runs, or `null` for never.
     *
     * @since 1.0.0
     */
    public val rotation: TlsRotation? = builder.rotation

    /**
     * Whether a failure keeps the message of the server.
     *
     * @since 1.0.0
     */
    public val isDiagnosed: Boolean = builder.isDiagnosed

    /**
     * The names of the caches.
     *
     * @since 1.0.0
     */
    public val caches: Set<String> get() = steps.caches.keys

    /**
     * Whether the subscriptions are switched on.
     *
     * @since 1.0.0
     */
    public val isSubscribing: Boolean get() = steps.subscriptions.isNotEmpty()

    override fun ValidationScope.validate() {
        if (steps.clients.isEmpty()) fail("must describe the client", ViolationCodes.MISSING_CLIENT)
        val isAmbiguous = steps.clusters.isNotEmpty() && steps.sentinels.isNotEmpty()
        if (isAmbiguous) fail(::topology, "must be a cluster or Sentinel, not both", ViolationCodes.AMBIGUOUS_TOPOLOGY)
        if (!indicators.matches(indicator)) fail(::indicator, INDICATOR_MESSAGE, ViolationCodes.INVALID_NAME)
        between(
            property = ::drainTimeout,
            duration = drainTimeout,
            range = Duration.ZERO..RedisBuilder.MAX_DRAIN_TIMEOUT,
        )
        if (!caches.all(::isCacheName)) fail(::caches, CACHE_MESSAGE, ViolationCodes.INVALID_NAME)
        val isBound = isSubscribing || caches.isNotEmpty()
        val isSingle = topology == RedisTopology.Single
        if (isBound && !isSingle) fail(::topology, SINGLE_MESSAGE, ViolationCodes.SINGLE_REQUIRED)
    }

    override fun toString(): String =
        "RedisConfiguration($label, topology=$topology, caches=$caches, isSubscribing=$isSubscribing, impact=$impact)"

    private companion object {
        const val INDICATOR_MESSAGE: String = "must be a lower-case letter, then lower-case letters, digits, _ and -"
        const val CACHE_MESSAGE: String = "must have names of lower-case letters, digits, ., _ and -"
        const val SINGLE_MESSAGE: String = "must be a single server for subscriptions and caches"
        val indicators: Regex = Regex("[a-z][a-z0-9_-]{0,62}")

        fun topologyOf(steps: RedisSteps): RedisTopology {
            val cluster = RedisTopology.Cluster.takeIf { steps.clusters.isNotEmpty() }
            return cluster ?: RedisTopology.Sentinel.takeIf { steps.sentinels.isNotEmpty() } ?: RedisTopology.Single
        }
    }
}
