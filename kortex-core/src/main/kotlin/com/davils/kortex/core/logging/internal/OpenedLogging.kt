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

package com.davils.kortex.core.logging.internal

import com.davils.kheck.core.Logging
import com.davils.kheck.core.LoggingMeters
import com.davils.kollect.core.MeterRegistry
import com.davils.kore.kheck.LogLevel
import com.davils.kore.kheck.Logger
import com.davils.kortex.core.logging.ServiceLogging
import kotlin.time.Duration

internal class OpenedLogging(
    private val logging: Logging,
    registry: MeterRegistry,
    override val closeTimeout: Duration,
    minimum: () -> LogLevel,
) : ServiceLogging {
    private val meters: LoggingMeters = logging.bindTo(registry)

    override val logger: Logger = LevelGate(inner = logging.logger(""), minimum = minimum)

    override suspend fun close(timeout: Duration) {
        try {
            val _ = logging.close(timeout)
        } finally {
            meters.close()
        }
    }
}
