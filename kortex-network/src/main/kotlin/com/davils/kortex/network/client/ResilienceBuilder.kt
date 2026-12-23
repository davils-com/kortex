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

package com.davils.kortex.network.client

import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Configures the [Resilience] of the clients, or of one target, which then replaces that of the clients; every
 * property starts at its default.
 *
 * ```kotlin
 * clients {
 *     resilience { maxAttempts = 2 }
 *     target("payments") {
 *         resilience { retryRatio = 0.05 }
 *     }
 * }
 * ```
 *
 * Not thread-safe; used only while the service is assembled.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class ResilienceBuilder internal constructor(defaults: Resilience) : ValidatingBuilder<Resilience>() {
    override val subject: String get() = "resilience"

    /**
     * The most attempts of a call, the first one included; [DEFAULT_MAX_ATTEMPTS] by default.
     *
     * @since 1.0.0
     */
    public var maxAttempts: Int = defaults.maxAttempts
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The retries one first attempt earns; [DEFAULT_RETRY_RATIO] by default.
     *
     * @since 1.0.0
     */
    public var retryRatio: Double = defaults.retryRatio
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The retries per second always allowed; [DEFAULT_MIN_RETRIES_PER_SECOND] by default.
     *
     * @since 1.0.0
     */
    public var minRetriesPerSecond: Double = defaults.minRetriesPerSecond
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The time over which the budget counts; [DEFAULT_RETRY_WINDOW] by default.
     *
     * @since 1.0.0
     */
    public var retryWindow: Duration = defaults.retryWindow
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How many more requests than accepted calls are made before the client throttles; [DEFAULT_MULTIPLIER] by
     * default.
     *
     * @since 1.0.0
     */
    public var throttleMultiplier: Double = defaults.throttleMultiplier
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The time over which the throttle counts; [DEFAULT_THROTTLE_WINDOW] by default.
     *
     * @since 1.0.0
     */
    public var throttleWindow: Duration = defaults.throttleWindow
        set(value) {
            checkOpen()
            field = value
        }

    override fun assemble(): Resilience = Resilience(
        maxAttempts = maxAttempts,
        retryRatio = retryRatio,
        minRetriesPerSecond = minRetriesPerSecond,
        retryWindow = retryWindow,
        throttleMultiplier = throttleMultiplier,
        throttleWindow = throttleWindow,
    )

    /**
     * The defaults and bounds of the resilience of the clients.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The most attempts of a call by default.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_MAX_ATTEMPTS: Int = 3

        /**
         * The most attempts of a call allowed.
         *
         * @since 1.0.0
         */
        public const val MAX_ATTEMPTS: Int = 10

        /**
         * The retries one first attempt earns by default: one retry for every ten calls.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_RETRY_RATIO: Double = 0.1

        /**
         * The largest share of retries.
         *
         * @since 1.0.0
         */
        public const val MAX_RETRY_RATIO: Double = 1.0

        /**
         * The retries per second always allowed by default.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_MIN_RETRIES_PER_SECOND: Double = 1.0

        /**
         * The most retries per second that may always be allowed.
         *
         * @since 1.0.0
         */
        public const val MAX_RETRIES_PER_SECOND: Double = 1_000.0

        /**
         * How many more requests than accepted calls are made by default before the client throttles.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_MULTIPLIER: Double = 2.0

        /**
         * The smallest multiplier of the throttle.
         *
         * @since 1.0.0
         */
        public const val MIN_MULTIPLIER: Double = 1.0

        /**
         * The largest multiplier of the throttle.
         *
         * @since 1.0.0
         */
        public const val MAX_MULTIPLIER: Double = 10.0

        /**
         * The time over which the budget counts by default.
         *
         * @since 1.0.0
         */
        public val DEFAULT_RETRY_WINDOW: Duration = 10.seconds

        /**
         * The time over which the throttle counts by default.
         *
         * @since 1.0.0
         */
        public val DEFAULT_THROTTLE_WINDOW: Duration = 2.minutes

        /**
         * The shortest window of the budget and the throttle.
         *
         * @since 1.0.0
         */
        public val MIN_WINDOW: Duration = 1.seconds

        /**
         * The longest window of the budget and the throttle.
         *
         * @since 1.0.0
         */
        public val MAX_WINDOW: Duration = 1.hours
    }
}
