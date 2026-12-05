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

package com.davils.kortex.plugin.kron

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableMap
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.core.configuration.DurationText
import com.davils.kron.core.JobId
import com.davils.kron.core.SchedulerBuilder
import com.davils.kron.core.SchedulerLimits
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlin.time.Duration

private const val UTC: String = "UTC"
private const val MAX_PAUSED: Int = 256
private const val PAUSED_MESSAGE: String = "must name at most $MAX_PAUSED jobs by ids kron accepts"

/**
 * The section `scheduling` of the configuration of a service: its scheduler of kron and the triggers of its jobs,
 * turned into the configuration of [Scheduling] by [schedulingSection].
 *
 * ```yaml
 * scheduling:
 *   zone: Europe/Berlin
 *   parallelism: 4
 *   jobs:
 *     cleanup:
 *       cron: "0 3 * * *"
 * ```
 *
 * Immutable and thread-safe.
 *
 * @property name the name of the scheduler.
 * @property zone the time zone cron expressions are read in, such as `Europe/Berlin`.
 * @property parallelism how many runs may run at once.
 * @property failureThreshold how many failed runs in a row make the scheduler unhealthy.
 * @property maxJobs the most jobs of the scheduler.
 * @property eventCapacity how many events the scheduler buffers.
 * @property drainTimeout how long the shutdown lets runs finish.
 * @property coordination how coordinated jobs are coordinated.
 * @param jobsById the jobs by their ids, written as `jobs`.
 * @property paused the ids of the jobs that skip their fires, the one setting a source of tuning such as the control
 *   plane may change while the service runs; an empty list pauses none.
 * @since 1.0.0
 */
@Serializable
public class SchedulingModel(
    public val name: String = SchedulerBuilder.DEFAULT_NAME,
    public val zone: String = UTC,
    public val parallelism: Int = SchedulerBuilder.DEFAULT_PARALLELISM,
    public val failureThreshold: Int = SchedulerBuilder.DEFAULT_FAILURE_THRESHOLD,
    public val maxJobs: Int = SchedulerLimits.DEFAULT_MAX_JOBS,
    public val eventCapacity: Int = SchedulerBuilder.DEFAULT_EVENT_CAPACITY,
    @Serializable(with = DurationText::class)
    public val drainTimeout: Duration = SchedulingBuilder.DEFAULT_DRAIN_TIMEOUT,
    public val coordination: SchedulingCoordination = SchedulingCoordination(),
    @SerialName("jobs")
    private val jobsById: Map<String, SchedulingJob> = emptyMap(),
    public val paused: List<String> = emptyList(),
) : Validatable {
    /**
     * The triggers and options of the jobs, by the ids the code binds their actions to.
     *
     * @since 1.0.0
     */
    @Transient
    public val jobs: Map<String, SchedulingJob> = jobsById.immutableMap()

    private val facts: List<Any?>
        get() = listOf(
            name,
            zone,
            parallelism,
            failureThreshold,
            maxJobs,
            eventCapacity,
            drainTimeout,
            coordination,
            jobsById,
            paused,
        )

    /**
     * Requires a time zone, job ids kron accepts and jobs with exactly one readable trigger.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        if (!isZone(zone)) fail(::zone, "must be a time zone such as Europe/Berlin", ViolationCodes.INVALID_ZONE)
        val isNamed = jobs.keys.all { id -> JobId.parseOrNull(id) != null }
        if (!isNamed) fail(::jobs, "must name jobs by ids kron accepts", ViolationCodes.INVALID_JOB)
        val isPausing = paused.size <= MAX_PAUSED && paused.all { id -> JobId.parseOrNull(id) != null }
        if (!isPausing) fail(::paused, PAUSED_MESSAGE, ViolationCodes.INVALID_JOB)
        each(::jobs, jobs) { job -> with(job) { validate() } }
    }

    /**
     * Compares the section.
     *
     * @param other the other object.
     * @return `true` if [other] is the same section.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is SchedulingModel && facts == other.facts

    /**
     * Hashes the section.
     *
     * @return the hash code.
     * @since 1.0.0
     */
    override fun hashCode(): Int = facts.hashCode()

    /**
     * Shows the section.
     *
     * @return the section as text.
     * @since 1.0.0
     */
    override fun toString(): String = "SchedulingModel(name=$name, zone=$zone, parallelism=$parallelism, " +
        "failureThreshold=$failureThreshold, maxJobs=$maxJobs, eventCapacity=$eventCapacity, " +
        "drainTimeout=$drainTimeout, coordination=$coordination, jobsById=$jobsById, paused=$paused)"
}
