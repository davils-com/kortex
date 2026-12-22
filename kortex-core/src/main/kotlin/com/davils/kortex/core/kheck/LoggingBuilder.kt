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

package com.davils.kortex.core.kheck

import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.kore.kheck.LogLevel
import com.davils.kore.kheck.Logger

/**
 * Describes where the events of a service are logged.
 *
 * Not thread-safe: a builder is filled by one caller and sealed by its evaluation, after which every setter throws.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class LoggingBuilder internal constructor() : ValidatingBuilder<LoggingConfiguration>() {
    override val subject: String get() = "logging"

    /**
     * The logger of kheck the application set up; required.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var logger: Logger? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The lowest level that is logged, [LogLevel.Trace] unless it is set, so that only the logger filters; the
     * section `logging` that a source of tuning sends while the service runs, such as from the control plane, replaces
     * it until the source sends another.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var level: LogLevel = LogLevel.Trace
        set(value) {
            checkOpen()
            field = value
        }

    override fun assemble(): LoggingConfiguration = LoggingConfiguration(configured = logger, level = level)
}
