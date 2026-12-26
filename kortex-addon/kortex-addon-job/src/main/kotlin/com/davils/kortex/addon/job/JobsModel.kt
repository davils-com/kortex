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

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableMap
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.addon.job.internal.between
import com.davils.kortex.addon.job.internal.bounded
import com.davils.kortex.addon.job.internal.directory
import com.davils.kortex.addon.job.internal.lease
import com.davils.kortex.addon.job.internal.mount
import com.davils.kortex.addon.job.internal.shown
import com.davils.kortex.addon.job.internal.tuned
import com.davils.kortex.addon.job.internal.zone
import com.davils.kortex.addon.job.internal.zoneOf
import com.davils.kortex.core.configuration.DurationText
import kotlinx.datetime.TimeZone
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlin.time.Duration

/**
 * The section `jobs` of the configuration: how the addon [Jobs] schedules. The part [jobs] changes while the service
 * runs, through the addon `Config` or the control plane; everything else is read at the start.
 *
 * ```yaml
 * jobs:
 *   zone: Europe/Berlin
 *   exclusivity: Coordinated
 *   jobs:
 *     ledger-close:
 *       cron: "0 3 * * *"
 *       timeout: 30m
 * ```
 *
 * Immutable and thread-safe.
 *
 * @property zone the time zone of the cron expressions that name none, as the IANA names it.
 * @property parallelism how many runs are in flight at once, for the exclusive jobs and for the others each.
 * @property maxJobs how many jobs the service holds, from 1 to 1000.
 * @property failureThreshold how many failed runs in a row of a job degrade the health.
 * @property defaultTimeout how long a run takes at most when its job does not say it, from a second to a day.
 * @property drainTimeout how long the runs in flight get to finish when the service stops, from a second to five
 * minutes.
 * @property exclusivity how the instances agree on the one that runs the exclusive jobs.
 * @property lease the name of the lease the instances compete for.
 * @property ttl how long another instance waits at most before it takes over from one that vanished, from 2 seconds to
 * 5 minutes.
 * @property claimRetention how long it is remembered that a run happened, from a second to 30 days; it has to outlast
 * the longest outage of the whole service, and the coordination keeps at most 100000 runs in that time, with
 * [Exclusivity.Files] no more than the mount lists.
 * @property mount the mount of the addon `FileSystem` that holds the state with [Exclusivity.Files]; it has to be
 * `ReadWrite`.
 * @property directory the directory of [mount] that holds the state.
 * @param describedJobs what changes about single jobs, by their id.
 * @since 1.0.0
 */
@Serializable
public class JobsModel(
    public val zone: String = "UTC",
    public val parallelism: Int = Limits.DEFAULT_PARALLELISM,
    public val maxJobs: Int = Limits.DEFAULT_MAX_JOBS,
    public val failureThreshold: Int = Limits.DEFAULT_FAILURE_THRESHOLD,
    @Serializable(with = DurationText::class)
    public val defaultTimeout: Duration = Limits.DEFAULT_TIMEOUT,
    @Serializable(with = DurationText::class)
    public val drainTimeout: Duration = Limits.DEFAULT_DRAIN,
    public val exclusivity: Exclusivity = Exclusivity.Coordinated,
    public val lease: String = "jobs",
    @Serializable(with = DurationText::class)
    public val ttl: Duration = Limits.DEFAULT_TTL,
    @Serializable(with = DurationText::class)
    public val claimRetention: Duration = Limits.DEFAULT_RETENTION,
    public val mount: String? = null,
    public val directory: String = "jobs",
    @SerialName("jobs")
    private val describedJobs: Map<String, JobTuningModel> = emptyMap(),
) : Validatable {
    /**
     * What changes about single jobs, by their id.
     *
     * @since 1.0.0
     */
    @Transient
    public val jobs: Map<String, JobTuningModel> = describedJobs.immutableMap()

    internal val timeZone: TimeZone get() = zoneOf(zone) ?: TimeZone.UTC

    private val facts: List<Any?>
        get() = listOf(
            zone,
            parallelism,
            maxJobs,
            failureThreshold,
            defaultTimeout,
            drainTimeout,
            exclusivity,
            lease,
            ttl,
            claimRetention,
            mount,
            directory,
            describedJobs,
        )

    /**
     * Requires every value of the jobs to be one the start accepts.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        zone(::zone, zone)
        bounded(::parallelism, parallelism, 1..Limits.MAX_PARALLELISM)
        bounded(::maxJobs, maxJobs, 1..Limits.MAX_JOBS)
        bounded(::failureThreshold, failureThreshold, 1..Limits.MAX_FAILURE_THRESHOLD)
        between(property = ::defaultTimeout, duration = defaultTimeout, range = Limits.timeouts)
        between(property = ::drainTimeout, duration = drainTimeout, range = Limits.drains)
        lease(::lease, lease)
        between(property = ::ttl, duration = ttl, range = Limits.ttls)
        between(property = ::claimRetention, duration = claimRetention, range = Limits.retentions)
        mount(property = ::mount, name = mount, exclusivity = exclusivity)
        directory(::directory, directory)
        jobs.forEach { (name, part) -> tuned(property = ::jobs, name = name, part = part) }
    }

    /**
     * Compares the jobs.
     *
     * @param other the other object.
     * @return `true` if [other] is the same jobs.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is JobsModel && facts == other.facts

    /**
     * Hashes the jobs.
     *
     * @return the hash code.
     * @since 1.0.0
     */
    override fun hashCode(): Int = facts.hashCode()

    /**
     * Shows the jobs, never a secret.
     *
     * @return the jobs as text.
     * @since 1.0.0
     */
    override fun toString(): String = "JobsModel(zone=${shown(zone)}, parallelism=$parallelism, maxJobs=$maxJobs, " +
        "failureThreshold=$failureThreshold, defaultTimeout=$defaultTimeout, drainTimeout=$drainTimeout, " +
        "exclusivity=$exclusivity, lease=${shown(lease)}, ttl=$ttl, claimRetention=$claimRetention, " +
        "mount=${shown(mount)}, directory=${shown(directory)}, jobs=${shown(jobs)})"
}
