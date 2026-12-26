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

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.addon.redis.internal.Patterns
import com.davils.kredis.cache.Cache
import com.davils.kredis.cluster.Cluster
import com.davils.kredis.core.Client
import com.davils.kredis.core.codec.Codec
import com.davils.kredis.core.command.BlockingCommands
import com.davils.kredis.patterns.idempotency.IdempotencyBuilder
import com.davils.kredis.patterns.idempotency.IdempotencyStore
import com.davils.kredis.patterns.lock.Locks
import com.davils.kredis.patterns.lock.LocksBuilder
import com.davils.kredis.patterns.queue.Queue
import com.davils.kredis.patterns.queue.QueueBuilder
import com.davils.kredis.patterns.ratelimit.RateLimit
import com.davils.kredis.patterns.ratelimit.RateLimiter
import com.davils.kredis.patterns.ratelimit.RateLimiterBuilder
import com.davils.kredis.pubsub.PubSub
import com.davils.kredis.sentinel.Sentinel

/**
 * The open Redis of a service, the instance of [Redis]; the addon closes it when the service stops.
 *
 * [commands] runs every command of kredis whatever the topology is: the ones of its module `commands`, the scripts and
 * functions, the JSON documents, the search, the time series and the probabilistic types. The patterns this class
 * builds report to the telemetry of the service.
 *
 * Thread-safe.
 *
 * @property commands what runs the commands: [client], [cluster] or [sentinel].
 * @property client the client of a single server, with its pipelines and transactions, or `null`.
 * @property cluster the client of a cluster, or `null`.
 * @property sentinel the client of the primary behind Sentinel, or `null`.
 * @property pubSub the subscriptions, or `null` when they are switched off.
 * @param caches the caches by their names.
 * @param patterns what builds the patterns.
 * @since 1.0.0
 */
public class RedisSession @DavilsInternal internal constructor(
    public val commands: BlockingCommands,
    public val client: Client?,
    public val cluster: Cluster?,
    public val sentinel: Sentinel?,
    public val pubSub: PubSub?,
    private val caches: Map<String, Cache>,
    private val patterns: Patterns,
) {
    /**
     * Returns a cache of the configuration.
     *
     * @param name the name of the cache.
     * @return the cache.
     * @throws IllegalArgumentException if the configuration has no cache [name].
     * @since 1.0.0
     */
    public fun cache(name: String): Cache = requireNotNull(caches[name]) { "The configuration has no such cache" }

    /**
     * Builds locks and elections. They save work and do not protect data: after a failover a lock can have two holders,
     * see [Redis]. With the subscriptions switched on a waiting holder is woken as soon as a lock is free.
     *
     * @param block the description, as kredis takes it.
     * @return the locks.
     * @throws com.davils.kore.core.validation.report.ValidationException if the description is invalid.
     * @since 1.0.0
     */
    public fun locks(block: LocksBuilder.() -> Unit = {}): Locks = patterns.locks(commands, pubSub, block)

    /**
     * Builds a limiter that all instances of the service share.
     *
     * @param limit how much is let through.
     * @param block the description, as kredis takes it.
     * @return the limiter.
     * @throws com.davils.kore.core.validation.report.ValidationException if the description is invalid.
     * @since 1.0.0
     */
    public fun rateLimiter(limit: RateLimit, block: RateLimiterBuilder.() -> Unit = {}): RateLimiter =
        patterns.rateLimiter(commands, limit, block)

    /**
     * Builds a store that lets a request run once and answers its repetitions with the first result.
     *
     * @param block the description, as kredis takes it.
     * @return the store.
     * @throws com.davils.kore.core.validation.report.ValidationException if the description is invalid.
     * @since 1.0.0
     */
    public fun idempotency(block: IdempotencyBuilder.() -> Unit = {}): IdempotencyStore =
        patterns.idempotency(commands, block)

    /**
     * Builds a queue whose messages arrive at least once. It needs a single server.
     *
     * @param V the type of the messages.
     * @param codec how a message is written and read.
     * @param block the description, as kredis takes it; the name and the consumer are required.
     * @return the queue.
     * @throws IllegalStateException if the service reaches a cluster or Sentinel.
     * @throws com.davils.kore.core.validation.report.ValidationException if the description is invalid.
     * @since 1.0.0
     */
    public fun <V> queue(codec: Codec<V>, block: QueueBuilder.() -> Unit): Queue<V> =
        patterns.queue(checkNotNull(client) { "A queue needs a single server" }, codec, block)

    /**
     * Shows what is open.
     *
     * @return the session as text.
     * @since 1.0.0
     */
    override fun toString(): String = "RedisSession($commands, caches=${caches.keys}, hasPubSub=${pubSub != null})"
}
