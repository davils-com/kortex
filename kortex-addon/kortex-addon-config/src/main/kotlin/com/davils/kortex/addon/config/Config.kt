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

package com.davils.kortex.addon.config

import com.davils.kaddon.core.addon.Addon
import com.davils.kaddon.core.addon.createAddon
import com.davils.kollect.core.health.Impact
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.addon.config.internal.ConfigSession
import com.davils.kortex.addon.config.internal.SectionFiles
import com.davils.kortex.addon.config.internal.log
import com.davils.kortex.addon.filesystem.FileSystem
import com.davils.kortex.core.extension.explained
import com.davils.kortex.core.health.HealthIndicators
import com.davils.kortex.core.health.IndicatorContribution
import com.davils.kortex.core.logging.EventLog
import com.davils.kortex.core.logging.EventLogs
import com.davils.kortex.core.tuning.TuningSources

private const val ID: String = "com.davils.kortex.config"
private const val INDICATOR: String = "config"
private const val BELOW_THE_AGENT: Int = -100

/**
 * The configuration of a service while it runs; its instance is [Configs].
 *
 * **The sections of `launch`.** With [ConfigBuilder.follow] the addon reads the files of every section again in an
 * interval, from the same files, profiles, variables and overrides and with the same checks as at the start, and hands
 * what changed to the sections that take changes while they run, such as `logging` and `clients`. A config of the
 * control plane, which arrives through the agent, wins over a file where both set the same key.
 *
 * - A file that is not valid any more is refused as a whole. The section keeps its last good values, the log and
 *   [ReloadEvent.Refused] name the places, never a value, and the health is degraded until the file is valid.
 * - A changed secret, a value marked `@RequiresRestart`, a change that removes a value, a section that is only read at
 *   the start and a change the section refuses wait for the next start: [ReloadEvent.RestartRequired] and
 *   [Configs.waiting] say so.
 *
 * **The configurations of the application.** A definition of konfig that the application declares with
 * [ConfigBuilder.configuration], or another addon through [Configurations], lies in `<id>.yaml` of a mount of the addon
 * `FileSystem`, below its profiles such as `<id>.production.yaml` and its variables. [Configs.find] returns it live; a
 * text that is not valid keeps the last good value. It is written with `Config.update` when its mount is `ReadWrite`.
 *
 * @since 1.0.0
 */
public val Config: Addon<ConfigBuilder, ConfigConfiguration, Configs> =
    createAddon(id = ID, configuration = ::ConfigBuilder) {
        val settings = configuration
        val files = requires(FileSystem)
        val contributed = declare(Configurations)
        val sections = SectionFiles(settings.sections)
        val session = ConfigSession(settings = settings, contributed = contributed, sections = sections)
        extend(TuningSources, sections, BELOW_THE_AGENT)
        extend(
            HealthIndicators,
            IndicatorContribution(name = INDICATOR, indicator = session, impact = Impact.Degrading),
        )
        extend(EventLogs, EventLog(ReloadEvent.TOPIC) { event -> log(event) })
        stop { _ -> session.close() }
        start { explained { session.open(context = this, files = files.get()) } }
    }
