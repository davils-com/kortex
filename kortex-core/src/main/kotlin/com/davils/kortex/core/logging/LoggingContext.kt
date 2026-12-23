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

import com.davils.kollect.core.MeterRegistry
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlin.time.Clock
import kotlin.time.TimeSource

/**
 * What a service offers the logging that a [LoggingProvider] opens.
 *
 * Immutable and thread-safe.
 *
 * @property scope the scope of the service, which ends after the logging was closed.
 * @property dispatcher the dispatcher of the service.
 * @property meters the meters of the service.
 * @property clock the clock of the service.
 * @property timeSource the time source of the service.
 * @since 1.0.0
 */
public class LoggingContext internal constructor(
    public val scope: CoroutineScope,
    public val dispatcher: CoroutineDispatcher,
    public val meters: MeterRegistry,
    public val clock: Clock,
    public val timeSource: TimeSource.WithComparableMarks,
) {
    /**
     * Names the context.
     *
     * @return the context as text.
     * @since 1.0.0
     */
    override fun toString(): String = "LoggingContext"
}
