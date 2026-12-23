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

import com.davils.kore.kheck.LogLevel
import kotlinx.serialization.Serializable

/**
 * The section `logging` of the configuration of a service: the lowest level its events are logged at, turned into
 * the configuration of [Logging] by [LoggingSection] and the one section of [Logging] that a source of tuning, such
 * as the control plane, may change while the service runs.
 *
 * ```yaml
 * logging:
 *   level: Info
 * ```
 *
 * Immutable and thread-safe.
 *
 * @property level the lowest level that is logged.
 * @since 1.0.0
 */
@Serializable
public class LoggingModel(public val level: LogLevel = LogLevel.Trace) {
    /**
     * Compares the section.
     *
     * @param other the other object.
     * @return `true` if [other] is the same section.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is LoggingModel && level == other.level

    /**
     * Hashes the section.
     *
     * @return the hash code.
     * @since 1.0.0
     */
    override fun hashCode(): Int = level.hashCode()

    /**
     * Shows the section.
     *
     * @return the section as text.
     * @since 1.0.0
     */
    override fun toString(): String = "LoggingModel(level=$level)"
}
