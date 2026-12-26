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

import com.davils.kaddon.core.addon.Addon
import com.davils.kaddon.core.addon.createAddon
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.addon.redis.internal.RedisRuntime
import com.davils.kortex.addon.redis.internal.log
import com.davils.kortex.core.extension.explained
import com.davils.kortex.core.health.HealthIndicators
import com.davils.kortex.core.health.IndicatorContribution
import com.davils.kortex.core.logging.EventLog
import com.davils.kortex.core.logging.EventLogs

private const val ID: String = "com.davils.kortex.redis"
private const val LABEL: String = "redis"
private val names: Regex = Regex("[a-z]([a-z0-9-]{0,30}[a-z0-9])?")

/**
 * The Redis of a service on kredis; its instance is [RedisSession].
 *
 * The service reaches a single server, a cluster or a primary behind Sentinel. When it stops, the subscriptions end
 * first, then the calls in flight get [RedisBuilder.drainTimeout] to finish.
 *
 * - **Security.** The connections use TLS 1.3 with the anchors of the configuration, never the trust store of the JDK,
 *   and a server whose certificate does not name it is refused. Plain text has to be switched on, and the profile
 *   `production` of `launch` refuses it. A cluster and Sentinel announce addresses: the certificate of a node has to
 *   name the announced one.
 * - **Rotation.** With [RedisSection] the certificates and a password from a file are read again while the service
 *   runs. A connection logs in again with the new password, and every new connection uses the new certificates. The
 *   shared connections stay open as long as they work, so one keeps the certificate it was opened with.
 * - **Subscriptions, caches and queues** need a single server: kredis offers them on one client, so the configuration
 *   refuses them for a cluster and for Sentinel.
 * - **Locks are no coordination.** A lock or a leader of Redis can have two holders after a failover, because replicas
 *   follow asynchronously. Use it to save work, never to protect data; for that take the
 *   [Coordination][com.davils.kortex.core.coordination.Coordination] of the agent or of the addon `Postgres`.
 *
 * A second Redis is an addon of its own, [redis].
 *
 * @since 1.0.0
 */
public val Redis: Addon<RedisBuilder, RedisConfiguration, RedisSession> = addonOf(id = ID, label = LABEL)

/**
 * Returns the addon for a further Redis of a service, next to [Redis] and independent of it, with its section
 * [redisSection]. Keep it in a top-level value: the addon is found with it again.
 *
 * ```kotlin
 * val Sessions = redis("sessions")
 * ```
 *
 * @param name the name of the Redis: a lower-case letter, then at most 31 lower-case letters, digits and hyphens.
 * @return the addon `com.davils.kortex.redis.<name>`, `redis-<name>` in the health and the telemetry.
 * @throws IllegalArgumentException if [name] breaks its rule.
 * @since 1.0.0
 */
public fun redis(name: String): Addon<RedisBuilder, RedisConfiguration, RedisSession> {
    require(isRedisName(name)) { "The name of a Redis is a lower-case letter, then letters, digits and hyphens" }
    return addonOf(id = "$ID.$name", label = "$LABEL-$name")
}

internal fun isRedisName(name: String): Boolean = names.matches(name)

private fun addonOf(id: String, label: String): Addon<RedisBuilder, RedisConfiguration, RedisSession> =
    createAddon(id = id, configuration = { RedisBuilder(label) }) {
        val settings = configuration
        val runtime = RedisRuntime(settings = settings, label = label)
        extend(
            HealthIndicators,
            IndicatorContribution(name = settings.indicator, indicator = runtime.health, impact = settings.impact),
        )
        extend(EventLogs, EventLog(runtime.topic) { event -> log(event) })
        stop { _ -> runtime.close(this) }
        started { runtime.announced.follow(this) }
        start { explained { runtime.open(this) } }
    }
