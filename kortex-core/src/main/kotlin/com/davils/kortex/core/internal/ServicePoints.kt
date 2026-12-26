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
package com.davils.kortex.core.internal

import com.davils.kaddon.core.addon.Addon
import com.davils.kaddon.core.addon.Unconfigured
import com.davils.kaddon.core.addon.UnconfiguredBuilder
import com.davils.kaddon.core.addon.createAddon
import com.davils.kaddon.core.extension.Extensions
import com.davils.kaddon.core.health.HealthStatus
import com.davils.knot.failure.sink.FailureSink
import com.davils.kortex.core.coordination.Coordinations
import com.davils.kortex.core.extension.ServiceExtensions
import com.davils.kortex.core.extension.ServiceFailureSinks
import com.davils.kortex.core.flags.FlagSources
import com.davils.kortex.core.health.HealthIndicators
import com.davils.kortex.core.logging.EventLogs
import com.davils.kortex.core.logging.LoggingProvider
import com.davils.kortex.core.logging.ServiceLoggings
import com.davils.kortex.core.process.ProcessProvider
import com.davils.kortex.core.process.ServiceProcesses
import com.davils.kortex.core.tuning.TuningSources

internal class ServicePoints(isStopping: () -> Boolean, health: suspend () -> HealthStatus) {
    private var points: Points? = null

    private val declared: Points get() = checkNotNull(points) { UNDECLARED }

    val loggings: Extensions<LoggingProvider> get() = declared.loggings

    val processes: Extensions<ProcessProvider> get() = declared.processes

    val sinks: Extensions<FailureSink> get() = declared.sinks

    val addon: Addon<UnconfiguredBuilder, Unconfigured, ServiceExtensions> = createAddon(id = ServiceExtensions.ID) {
        points = Points(
            loggings = declare(ServiceLoggings),
            processes = declare(ServiceProcesses),
            sinks = declare(ServiceFailureSinks),
        )
        val extensions = ServiceExtensions(
            indicators = declare(HealthIndicators),
            logs = declare(EventLogs),
            tunings = declare(TuningSources),
            flags = declare(FlagSources),
            coordinations = declare(Coordinations),
            health = health,
            stopping = isStopping,
        )
        start { extensions }
    }

    private class Points(
        val loggings: Extensions<LoggingProvider>,
        val processes: Extensions<ProcessProvider>,
        val sinks: Extensions<FailureSink>,
    )

    private companion object {
        const val UNDECLARED: String = "The points of a service are declared once its host is described"
    }
}
