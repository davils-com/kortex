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

package com.davils.kortex.addon.redis

import com.davils.kollect.core.health.Impact
import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.kortex.addon.redis.internal.RedisSteps
import com.davils.kortex.core.configuration.TlsRotation
import com.davils.kredis.cache.CacheBuilder
import com.davils.kredis.core.ClientBuilder
import com.davils.kredis.pubsub.PubSubBuilder
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Describes the Redis of a service for [Redis] and [redis].
 *
 * ```kotlin
 * install(Redis) {
 *     client {
 *         endpoint { host = "redis.internal" }
 *         credentials(username = "orders", password = password)
 *         tls { context = tls }
 *     }
 *     cache("products")
 * }
 * ```
 *
 * [client] alone reaches a single server. With [cluster] or [sentinel] it describes the connections to every node, then
 * without an endpoint.
 *
 * @param label the name of the Redis in the telemetry.
 * @since 1.0.0
 */
@DavilsDsl
public class RedisBuilder internal constructor(private val label: String) : ValidatingBuilder<RedisConfiguration>() {
    private val clients: MutableList<ClientBuilder.() -> Unit> = mutableListOf()
    private val clusters: MutableList<RedisClusterBuilder.() -> Unit> = mutableListOf()
    private val sentinels: MutableList<RedisSentinelBuilder.() -> Unit> = mutableListOf()
    private val subscriptions: MutableList<PubSubBuilder.() -> Unit> = mutableListOf()
    private val caches: MutableMap<String, List<CacheBuilder.() -> Unit>> = linkedMapOf()

    /**
     * Whether the service only starts once it reached Redis; `true` by default. Otherwise it is down until then and
     * tries in the background.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var isConnectedOnStart: Boolean = true
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long the calls in flight get to finish when the service stops, up to [MAX_DRAIN_TIMEOUT];
     * [DEFAULT_DRAIN_TIMEOUT] by default. The time the host grants the stop of an addon limits it.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var drainTimeout: Duration = DEFAULT_DRAIN_TIMEOUT
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The name of the health indicator; `redis` by default, and `redis_reporting` for an addon named `reporting`.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var indicator: String = label.replace(oldChar = '-', newChar = '_')
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * What an unreachable Redis means for the health of the service; [Impact.Critical] by default. A service that only
     * caches in Redis works without it and takes [Impact.Degrading].
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var impact: Impact = Impact.Critical
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How the certificates are read again while the service runs, or `null`, the default, for never; [RedisSection]
     * sets it.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var rotation: TlsRotation? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Whether a failure keeps the message of the server, which can quote data; `false` by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var isDiagnosed: Boolean = false
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Describes the connections: the credentials, TLS, the pool, the timeouts, the resilience and the limits, and for a
     * single server also the endpoint, the replicas and the tracking of a near cache. A block of it, such as
     * `tls { }`, is declared once in all. The addon itself declares `name`, `logger`, `failures` and `telemetry { }`.
     *
     * @param block the description, as kredis takes it.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun client(block: ClientBuilder.() -> Unit) {
        checkOpen()
        clients += block
    }

    /**
     * Reaches a cluster instead of a single server.
     *
     * @param block the description.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun cluster(block: RedisClusterBuilder.() -> Unit) {
        checkOpen()
        clusters += block
    }

    /**
     * Reaches the primary that Redis Sentinel names instead of a single server.
     *
     * @param block the description.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun sentinel(block: RedisSentinelBuilder.() -> Unit) {
        checkOpen()
        sentinels += block
    }

    /**
     * Switches the subscriptions on, [RedisSession.pubSub]; they need a single server. Messages are lost while the
     * service is not connected; use a [queue][RedisSession.queue] for those that must arrive.
     *
     * @param block the description, as kredis takes it.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun pubSub(block: PubSubBuilder.() -> Unit = {}) {
        checkOpen()
        subscriptions += block
    }

    /**
     * Adds a cache, [RedisSession.cache]; it needs a single server. A near cache needs `tracking { }` of [client] as
     * well. Declaring [name] again adds to its description.
     *
     * @param name the name of the cache, which starts its keys: at most 64 lower-case letters, digits, `.`, `_`
     * and `-`.
     * @param block the description, as kredis takes it.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun cache(name: String, block: CacheBuilder.() -> Unit = {}) {
        checkOpen()
        caches[name] = caches[name].orEmpty() + block
    }

    override fun assemble(): RedisConfiguration = RedisConfiguration(
        label = label,
        steps = RedisSteps(
            clients = clients,
            clusters = clusters,
            sentinels = sentinels,
            subscriptions = subscriptions,
            caches = caches,
        ),
        builder = this,
    )

    /**
     * The defaults and limits of the addon.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * How long the calls in flight get to finish unless another time is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_DRAIN_TIMEOUT: Duration = 5.seconds

        /**
         * The longest time the calls in flight get to finish.
         *
         * @since 1.0.0
         */
        public val MAX_DRAIN_TIMEOUT: Duration = 5.minutes
    }
}
