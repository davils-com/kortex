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
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Configures the [Timeouts] of the clients; every property starts at its default.
 *
 * ```kotlin
 * install(Clients) {
 *     timeouts { answer = 5.seconds }
 * }
 * ```
 *
 * Not thread-safe; used only while the service is assembled.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class TimeoutsBuilder internal constructor() : ValidatingBuilder<Timeouts>() {
    override val subject: String get() = "timeouts"

    /**
     * How long an attempt may take to open a connection to an endpoint, the handshake of TLS included; between
     * [MIN_TIMEOUT] and [MAX_TIMEOUT], [DEFAULT_CONNECT] by default. The first handshake of a process takes the
     * longest, so a shorter limit may leave out an endpoint that is well.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var connect: Duration = DEFAULT_CONNECT
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long an endpoint may take until its answer begins, that of a stream included, counted from the last
     * part of the body it was sent; between [MIN_TIMEOUT] and [MAX_TIMEOUT], [DEFAULT_ANSWER] by default. A call
     * shortens it with the socket timeout of kapi.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var answer: Duration = DEFAULT_ANSWER
        set(value) {
            checkOpen()
            field = value
        }

    override fun assemble(): Timeouts = Timeouts(connect = connect, answer = answer)

    /**
     * The defaults and limits of the timeouts.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * How long opening a connection may take, the handshake of TLS included, unless another duration is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_CONNECT: Duration = 3.seconds

        /**
         * How long an endpoint may take until its answer begins, unless another duration is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_ANSWER: Duration = 10.seconds

        /**
         * The shortest timeout that may be set.
         *
         * @since 1.0.0
         */
        public val MIN_TIMEOUT: Duration = 10.milliseconds

        /**
         * The longest timeout that may be set.
         *
         * @since 1.0.0
         */
        public val MAX_TIMEOUT: Duration = 10.minutes
    }
}
