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

package com.davils.kortex.core.logging

import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.kore.kheck.LogLevel
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import com.davils.kheck.core.LoggingBuilder as KheckBuilder

/**
 * Describes the logging of the addon [Logging].
 *
 * Not thread-safe: a builder is used only while its block runs.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class LoggingBuilder internal constructor() : ValidatingBuilder<LoggingConfiguration>() {
    private val blocks: MutableList<KheckBuilder.() -> Unit> = mutableListOf()

    override val subject: String get() = "logging"

    /**
     * The longest wait for the sinks when the logging closes; above zero and finite, 5 seconds by default. The grace
     * period of the shutdown bounds it as well.
     *
     * @since 1.0.0
     */
    public var closeTimeout: Duration = DEFAULT_CLOSE_TIMEOUT
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The lowest level that is logged, [LogLevel.Trace] unless it is set, so that only kheck filters; the section
     * `logging` that a source of tuning sends while the service runs replaces it until the source sends another.
     *
     * @since 1.0.0
     */
    public var level: LogLevel = LogLevel.Trace
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Configures kheck: its levels, its sinks and its masking; at most once. Without it kheck has no sink and writes
     * nothing.
     *
     * The block runs when the service opens the logging, after the rest of the service was found valid. Its
     * problems are reported under the id of the addon.
     *
     * @param block the configuration of kheck.
     * @since 1.0.0
     */
    public fun kheck(block: KheckBuilder.() -> Unit) {
        checkOpen()
        blocks += block
    }

    override fun assemble(): LoggingConfiguration = LoggingConfiguration(
        blocks = blocks,
        closeTimeout = closeTimeout,
        level = level,
    )

    private companion object {
        val DEFAULT_CLOSE_TIMEOUT: Duration = 5.seconds
    }
}
