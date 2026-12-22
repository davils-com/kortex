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

import com.davils.kore.kheck.Logger
import com.davils.kortex.core.ServiceEvent
import com.davils.kortex.core.plugin.Plugin
import com.davils.kortex.core.plugin.createPlugin
import com.davils.kortex.core.tuning.TuningSources
import com.davils.kortex.core.tuning.tunable

/**
 * Logs the events of the service through kheck, and the events of every topic contributed under [EventLogs], from the
 * moment the plugin starts until the scope of the plugin ends. The instance is the logger.
 *
 * @since 1.0.0
 */
public val Logging: Plugin<LoggingBuilder, LoggingConfiguration, Logger> =
    createPlugin(name = "logging", configuration = ::LoggingBuilder) {
        val settings = configuration
        val logs = collect(EventLogs)
        val sources = collect(TuningSources)
        start {
            val tuned = tunable(
                definition = LoggingSection.definition,
                baseline = LoggingModel(level = settings.level),
                sources = sources.all(),
                scope = scope,
            )
            val logger = LevelGate(settings.logger) { tuned.value.value.level }
            events.logServiceEvents(logger = logger, owner = scope)
            val contributed = logs.all().distinctBy { log -> log.topic }
            val followed = contributed.filter { log -> log.topic != ServiceEvent.TOPIC }
            followed.forEach { log -> log.follow(bus = events, logger = logger, owner = scope) }
            logger
        }
    }
