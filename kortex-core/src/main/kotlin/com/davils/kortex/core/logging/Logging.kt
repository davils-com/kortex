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

import com.davils.kaddon.core.addon.Addon
import com.davils.kaddon.core.addon.createAddon
import com.davils.kaddon.core.health.HealthStatus
import com.davils.kortex.core.extension.serviceExtensions
import com.davils.kortex.core.logging.internal.KheckLoggingProvider
import com.davils.kortex.core.tuning.tunable
import kotlinx.coroutines.launch
import com.davils.kheck.core.Logging as KheckLogging
import com.davils.kheck.core.health.HealthStatus as KheckStatus

private const val ID: String = "com.davils.kortex.logging"

/**
 * The logging of a service, which runs kheck, configured by [LoggingBuilder] and installed with
 * `install(Logging) { … }` in the `kaddon { }` of `kortex { }`; its id is `com.davils.kortex.logging`.
 *
 * ```kotlin
 * install(Logging) {
 *     level = LogLevel.Info
 *     kheck { console() }
 * }
 * ```
 *
 * The service, its shutdown, its failure handler, its event bus, its host and every addon write through it, and the
 * events of every topic contributed under [EventLogs] become records from the moment the addon starts until it stops.
 * Installed first, it stops last and logs what the other addons report while they stop.
 *
 * The service opens it as soon as its host is described, before any addon starts, whatever the order of the addons is,
 * and hands it the few records written until then. It closes as the last task of the shutdown, after the host and every
 * flushing task of the service, and not when the addon stops, because the host still logs then. Only the record
 * with which the shutdown reports its own end comes later and is dropped; the report of the shutdown holds the same.
 *
 * The section `logging` that a source of tuning sends while the service runs, such as from the control plane, replaces
 * [LoggingConfiguration.level] until the source sends another. kheck runs on the dispatcher, with the clocks and in the
 * scope of the service, which also takes its meters. A logging that cannot write degrades the health of the service and
 * never takes it down, so that an outage of the place the logs go to does not end the whole fleet.
 *
 * The instance is the [KheckLogging] of kheck, to change levels, to flush and to read statistics; the service
 * closes it.
 *
 * @since 1.0.0
 */
public val Logging: Addon<LoggingBuilder, LoggingConfiguration, KheckLogging> =
    createAddon(id = ID, configuration = ::LoggingBuilder) {
        val settings = configuration
        val provider = KheckLoggingProvider(settings)
        val extensions = serviceExtensions()
        extend(ServiceLoggings, provider)
        health { logging -> statusOf(logging) }
        start {
            val logging = provider.opened()
            val contributed = extensions.get()
            val tuned = tunable(
                definition = LoggingSection.definition,
                baseline = LoggingModel(level = settings.level),
                sources = contributed.tuningSources,
                scope = scope,
            )
            scope.launch { tuned.value.collect { model -> provider.limitTo(model.level) } }
            contributed.eventLogs.forEach { log -> log.follow(bus = events, logger = logger, owner = scope) }
            logging
        }
    }

private fun statusOf(logging: KheckLogging): HealthStatus {
    val health = logging.health()
    return when (health.status) {
        KheckStatus.Up -> HealthStatus.Up
        KheckStatus.Degraded, KheckStatus.Down -> HealthStatus.Degraded
    }
}
