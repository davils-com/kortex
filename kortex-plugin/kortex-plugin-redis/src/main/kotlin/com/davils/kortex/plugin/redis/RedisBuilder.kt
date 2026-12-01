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

package com.davils.kortex.plugin.redis

import com.davils.kollect.core.health.Impact
import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.kredis.core.ClientBuilder
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Describes the Redis client of a service: the description of kredis and how the plugin starts, checks and stops it.
 *
 * ```
 * install(Redis) {
 *     client {
 *         endpoint { host = "cache" }
 *         credentials("orders", secret)
 *         tls { context = clientContext }
 *     }
 * }
 * ```
 *
 * The plugin sets the telemetry of the client itself, from the pipeline of the service, so [client] must not
 * declare a `telemetry { }` block. Not thread-safe: a builder is filled by one caller and sealed by its evaluation,
 * after which every setter throws.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class RedisBuilder internal constructor() : ValidatingBuilder<RedisConfiguration>() {
    private var client: (ClientBuilder.() -> Unit)? = null
    private var isDescribedTwice: Boolean = false

    override val subject: String get() = "redis"

    /**
     * Whether the start of the service reaches the server once and fails when it cannot; true by default, so that a
     * service never runs without its cache. When it is off, the client connects on its first use.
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
     * How long the shutdown lets the commands in flight finish before the connections close; at most
     * [MAX_DRAIN_TIMEOUT]. The shutdown of the service must grant it in its grace period.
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
     * The name of the health indicator of the client: a lower-case letter, then lower-case letters, digits and `_`;
     * `redis` by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var indicator: String = DEFAULT_INDICATOR
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How far the client pulls the readiness of the service down; [Impact.Critical] by default.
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
     * Describes the client with the DSL of kredis; required, once. It is evaluated when the plugin starts, so a
     * problem of the description fails the start of the service with the report of kredis.
     *
     * @param configure the description.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun client(configure: ClientBuilder.() -> Unit) {
        checkOpen()
        isDescribedTwice = isDescribedTwice || client != null
        client = configure
    }

    override fun assemble(): RedisConfiguration = RedisConfiguration(
        client = client,
        isDescribedTwice = isDescribedTwice,
        isConnectedOnStart = isConnectedOnStart,
        drainTimeout = drainTimeout,
        indicator = indicator,
        impact = impact,
    )

    /**
     * The defaults and limits of the plugin.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The drain timeout unless another one is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_DRAIN_TIMEOUT: Duration = 5.seconds

        /**
         * The longest drain timeout.
         *
         * @since 1.0.0
         */
        public val MAX_DRAIN_TIMEOUT: Duration = 300.seconds

        /**
         * The name of the health indicator unless another one is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_INDICATOR: String = "redis"
    }
}
