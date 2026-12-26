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

package com.davils.kortex.addon.job

import com.davils.kaddon.core.addon.Addon
import com.davils.kaddon.core.addon.createAddon
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.addon.filesystem.FileSystem
import com.davils.kortex.addon.job.internal.JobsRuntime
import com.davils.kortex.addon.job.internal.log
import com.davils.kortex.core.extension.explained
import com.davils.kortex.core.extension.serviceExtensions
import com.davils.kortex.core.health.HealthIndicators
import com.davils.kortex.core.health.IndicatorContribution
import com.davils.kortex.core.logging.EventLog
import com.davils.kortex.core.logging.EventLogs

private const val ID: String = "com.davils.kortex.jobs"

/**
 * The scheduled jobs of a service on kron; its instance is [JobBoard].
 *
 * ```kotlin
 * install(Jobs) {
 *     uses(Postgres)
 *     job(JobId("ledger-close"), cron(nightly)) {
 *         timeout = 30.minutes
 *         action { checkNotNull(addon(Postgres)).database.closeLedger(scheduledAt, fence) }
 *     }
 * }
 * ```
 *
 * - **Where a job runs.** An exclusive job, the default, runs on one instance of the service: the one that holds a
 *   lease of the coordination, or a lock on a file. When it vanishes, another one takes over after
 *   [JobsBuilder.ttl] and continues the schedule. When it cannot prove its lease any more, it cancels its runs before
 *   another instance may lead. A service with exclusive jobs and nothing that coordinates it does not start. A job
 *   that is not exclusive runs on every instance and keeps no state.
 * - **At most once.** An instance claims every run of an exclusive job before it begins. A run whose instance dies in
 *   between is therefore lost and never repeated; when the coordination does not answer, the run does not happen and
 *   counts as failed. The action should fence its writes with [JobScope.fence], because a paused process may wake up
 *   and still finish what it began.
 * - **Bounds.** Every run has a timeout, and a run that waits longer than [JobDefinitionBuilder.maxWait] does not
 *   begin.
 * - **Operation.** The section `jobs` switches a job off, pauses it, and changes its cron expression or its timeout on
 *   every instance while the service runs. [JobBoard] operates the jobs of this instance.
 * - **Stop.** No run begins any more, and those in flight get [JobsBuilder.drainTimeout]. An addon that a job needs
 *   belongs into [JobsBuilder.uses], or it may stop first.
 *
 * @since 1.0.0
 */
public val Jobs: Addon<JobsBuilder, JobsConfiguration, JobBoard> =
    createAddon(id = ID, configuration = ::JobsBuilder) {
        val settings = configuration
        settings.uses.forEach { addon -> val _ = requires(addon) }
        val files = listOfNotNull(settings.model.mount).map { requires(FileSystem) }
        val extensions = serviceExtensions()
        val contributed = declare(JobDefinitions)
        val runtime = JobsRuntime(settings = settings, contributed = contributed)
        extend(
            HealthIndicators,
            IndicatorContribution(name = settings.indicator, indicator = runtime, impact = settings.impact),
        )
        extend(EventLogs, EventLog(JobsEvent.TOPIC) { event -> log(event) })
        stop { _ -> runtime.close(this) }
        started { runtime.begin(context = this, sources = extensions.get().tuningSources) }
        start {
            explained {
                val coordination = extensions.get().coordination
                runtime.open(context = this, files = files.firstOrNull()?.get(), shared = coordination)
            }
        }
    }
