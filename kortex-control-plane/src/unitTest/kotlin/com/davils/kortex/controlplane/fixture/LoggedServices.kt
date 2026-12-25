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

package com.davils.kortex.controlplane.fixture

import com.davils.kaddon.core.addon.Addon
import com.davils.kaddon.core.addon.Unconfigured
import com.davils.kaddon.core.addon.UnconfiguredBuilder
import com.davils.kaddon.core.addon.createAddon
import com.davils.kore.kheck.Logger
import com.davils.kortex.core.logging.LoggingContext
import com.davils.kortex.core.logging.LoggingProvider
import com.davils.kortex.core.logging.ServiceLogging
import com.davils.kortex.core.logging.ServiceLoggings
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

internal fun loggingOf(logs: Logs): Addon<UnconfiguredBuilder, Unconfigured, Logs> = createAddon(id = "com.acme.logs") {
    val logging = object : ServiceLogging {
        override val logger: Logger = logs

        override val closeTimeout: Duration = 1.seconds

        override suspend fun close(timeout: Duration): Unit = Unit
    }
    val provider = object : LoggingProvider {
        override fun open(context: LoggingContext): ServiceLogging = logging
    }
    extend(ServiceLoggings, provider)
    start { logs }
}
