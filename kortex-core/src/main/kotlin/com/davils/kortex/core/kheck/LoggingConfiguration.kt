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

import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kore.core.validation.violation.ViolationCode
import com.davils.kore.kheck.LogLevel
import com.davils.kore.kheck.Logger

/**
 * Where the events of a service are logged, as [LoggingBuilder] describes it.
 *
 * Immutable and thread-safe.
 *
 * @property level the lowest level that is logged.
 * @since 1.0.0
 */
public class LoggingConfiguration internal constructor(
    private val configured: Logger?,
    public val level: LogLevel = LogLevel.Trace,
) : Validatable {
    /**
     * The logger.
     *
     * @since 1.0.0
     */
    public val logger: Logger
        get() = checkNotNull(configured) { "Only a valid configuration is handed out" }

    override fun ValidationScope.validate() {
        if (configured != null) return
        fail(::configured, "is required", MISSING_LOGGER)
    }

    override fun toString(): String = "LoggingConfiguration(level=$level)"

    /**
     * The stable codes of the violations of the configuration.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * No logger is given.
         *
         * @since 1.0.0
         */
        public val MISSING_LOGGER: ViolationCode = ViolationCode("kortex.kheck.missing-logger")
    }
}
