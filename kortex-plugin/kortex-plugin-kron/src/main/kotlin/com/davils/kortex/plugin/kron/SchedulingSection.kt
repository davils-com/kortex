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

package com.davils.kortex.plugin.kron

import com.davils.konfig.core.ConfigDefinition
import com.davils.konfig.core.configuration
import com.davils.konfig.core.validated
import com.davils.kortex.core.configuration.Section
import com.davils.kortex.core.configuration.section
import com.davils.kron.core.JobContext
import com.davils.kron.core.JobId
import com.davils.kron.core.cron.CronExpression
import com.davils.kron.core.cron.CronParsing
import com.davils.kron.core.trigger.Trigger
import com.davils.kron.core.trigger.cron
import com.davils.kron.core.trigger.every
import kotlinx.datetime.TimeZoneContext
import kotlin.time.Duration

private const val SECTION: String = "scheduling"
private const val JOBS: String = "/jobs/"

internal val schedulingDefinition: ConfigDefinition<SchedulingModel> =
    configuration<SchedulingModel>(SECTION) { validated() }

/**
 * The section `scheduling` of the configuration of a service, which configures [Scheduling] from a
 * [SchedulingModel] and binds the jobs of the section to [actions].
 *
 * ```kotlin
 * val section = schedulingSection(actions = mapOf("cleanup" to { store.purge() }))
 * val scheduling = section.prepare(model, materials).getOrNull() ?: return
 * service(scope, dispatcher) {
 *     install(Scheduling, scheduling)
 * }
 * ```
 *
 * The section decides when and how a job runs, the code what it does. An enabled job of the section without an
 * action is reported as unbound at its place, so that a typo of an id never leaves a job silently unscheduled; a
 * disabled job is left out, and an action without a job of the section is not scheduled.
 *
 * @param actions what the jobs do, by their ids.
 * @return the section.
 * @since 1.0.0
 */
public fun schedulingSection(
    actions: Map<String, suspend JobContext.() -> Unit> = emptyMap(),
): Section<SchedulingModel, SchedulingBuilder> = section(schedulingDefinition) { model ->
    val enabled = model.jobs.filterValues(SchedulingJob::isEnabled)
    enabled.keys.filterNot(actions::containsKey).forEach { id -> unbound(at = JOBS + id) }
    val coordination = model.coordination
    configure {
        name = model.name
        zone = TimeZoneContext.System.get(model.zone)
        parallelism = model.parallelism
        failureThreshold = model.failureThreshold
        maxJobs = model.maxJobs
        eventCapacity = model.eventCapacity
        drainTimeout = model.drainTimeout
        this.coordination = coordination.mode
        leadership = coordination.leadership
        claimRetention = coordination.claimRetention
        enabled.forEach { (id, job) -> scheduled(id = id, job = job, action = actions.getValue(id)) }
    }
}

/**
 * The section `scheduling` for a service whose jobs all come from the code; see [schedulingSection].
 *
 * @since 1.0.0
 */
public val SchedulingSection: Section<SchedulingModel, SchedulingBuilder> = schedulingSection()

private fun SchedulingBuilder.scheduled(id: String, job: SchedulingJob, action: suspend JobContext.() -> Unit) {
    job(
        id = JobId(id),
        trigger = triggerOf(job),
        isCoordinated = job.isCoordinated,
        options = {
            overlap = job.overlap
            misfire = job.misfire
            timeout = job.timeout ?: Duration.INFINITE
            jitter = job.jitter
        },
        action = action,
    )
}

private fun triggerOf(job: SchedulingJob): Trigger {
    val parsed = job.cron?.let { text -> CronExpression.parse(text) } as? CronParsing.Parsed
    if (parsed != null) return cron(parsed.expression)
    return every(interval = job.every ?: Duration.INFINITE, initialDelay = job.initialDelay)
}
