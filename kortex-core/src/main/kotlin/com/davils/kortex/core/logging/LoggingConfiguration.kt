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

package com.davils.kortex.core.logging

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kore.core.validation.violation.ViolationCode
import com.davils.kore.kheck.LogLevel
import kotlin.time.Duration
import com.davils.kheck.core.LoggingBuilder as KheckBuilder

/**
 * The validated configuration of the addon [Logging].
 *
 * Immutable and thread-safe.
 *
 * @property closeTimeout the longest wait for the sinks when the logging closes.
 * @property level the lowest level that is logged unless a source of tuning sends another.
 * @since 1.0.0
 */
public class LoggingConfiguration internal constructor(
    blocks: List<KheckBuilder.() -> Unit>,
    public val closeTimeout: Duration,
    public val level: LogLevel,
) : Validatable {
    private val kheck: List<KheckBuilder.() -> Unit> = blocks.immutableList()

    internal fun configure(builder: KheckBuilder) {
        kheck.forEach { block -> builder.block() }
    }

    override fun ValidationScope.validate() {
        val isPossible = closeTimeout.isPositive() && closeTimeout.isFinite()
        if (!isPossible) fail(::closeTimeout, "must be above zero and finite", ViolationCodes.INVALID_CLOSE_TIMEOUT)
        if (kheck.size > 1) fail(::kheck, "is declared more than once", ViolationCode.DUPLICATE)
    }

    /**
     * Shows the timeout and whether kheck is configured.
     *
     * @return the configuration as text.
     * @since 1.0.0
     */
    override fun toString(): String =
        "LoggingConfiguration(level=$level, closeTimeout=$closeTimeout, isConfigured=${kheck.isNotEmpty()})"
}
