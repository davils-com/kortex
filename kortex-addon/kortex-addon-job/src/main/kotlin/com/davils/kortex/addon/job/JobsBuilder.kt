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

package com.davils.kortex.addon.job

import com.davils.kaddon.core.addon.Addon
import com.davils.kollect.core.health.Impact
import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.kron.core.JobId
import com.davils.kron.core.trigger.Trigger
import kotlin.time.Duration

/**
 * Describes [Jobs]. [JobsSection] sets the same values from the configuration.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class JobsBuilder internal constructor() : ValidatingBuilder<JobsConfiguration>() {
    private val definitions: MutableList<JobDefinition> = mutableListOf()
    private val needed: MutableList<Addon<*, *, *>> = mutableListOf()
    private val tunings: MutableMap<String, JobTuningModel> = linkedMapOf()

    override val subject: String get() = "jobs"

    /**
     * The time zone of the cron expressions that name none, as the IANA names it; `UTC` by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var zone: String = "UTC"
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How many runs are in flight at once, for the exclusive jobs and for the others each.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var parallelism: Int = Limits.DEFAULT_PARALLELISM
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How many jobs the service holds.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var maxJobs: Int = Limits.DEFAULT_MAX_JOBS
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How many failed runs in a row of a job degrade the health.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var failureThreshold: Int = Limits.DEFAULT_FAILURE_THRESHOLD
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long a run takes at most when its job does not say it.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var defaultTimeout: Duration = Limits.DEFAULT_TIMEOUT
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long the runs in flight get to finish when the service stops.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var drainTimeout: Duration = Limits.DEFAULT_DRAIN
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How the instances agree on the one that runs the exclusive jobs.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var exclusivity: Exclusivity = Exclusivity.Coordinated
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The name of the lease the instances compete for; `jobs` by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var lease: String = DEFAULT_NAME
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long another instance waits at most before it takes over from one that vanished.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var ttl: Duration = Limits.DEFAULT_TTL
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long it is remembered that a run happened. It has to outlast the longest outage of the whole service.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var claimRetention: Duration = Limits.DEFAULT_RETENTION
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The mount of the addon `FileSystem` that holds the state with [Exclusivity.Files]; it has to be `ReadWrite`.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var mount: String? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The directory of [mount] that holds the state; `jobs` by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var directory: String = DEFAULT_NAME
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The name of the health indicator; `jobs` by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var indicator: String = DEFAULT_NAME
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * What a job that fails again and again does to the service; it degrades it by default and never takes it down.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var impact: Impact = Impact.Degrading
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Adds a job.
     *
     * @param definition the job.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun job(definition: JobDefinition) {
        checkOpen()
        definitions += definition
    }

    /**
     * Describes a job.
     *
     * @param id the id of the job.
     * @param trigger when it runs, such as `cron(expression)`, `every(10.minutes)` or `once(instant)` of kron.
     * @param block describes the job.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun job(id: JobId, trigger: Trigger, block: JobDefinitionBuilder.() -> Unit) {
        collect(
            target = definitions,
            builder = JobDefinitionBuilder(id, trigger),
            property = JobsConfiguration::definitions,
            block = block,
        )
    }

    /**
     * Names the addons the jobs use. They have to be installed; they start before [Jobs] and stop after it, so that a
     * run in flight can finish with them. The addon that brings the coordination belongs here as well.
     *
     * @param addons the addons.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun uses(vararg addons: Addon<*, *, *>) {
        checkOpen()
        needed += addons
    }

    /**
     * Changes a job by its id, as the part `jobs` of the section does.
     *
     * @param id the id of the job.
     * @param tuning what changes.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun tune(id: JobId, tuning: JobTuningModel) {
        checkOpen()
        tunings[id.value] = tuning
    }

    internal fun take(model: JobsModel) {
        zone = model.zone
        parallelism = model.parallelism
        maxJobs = model.maxJobs
        failureThreshold = model.failureThreshold
        defaultTimeout = model.defaultTimeout
        drainTimeout = model.drainTimeout
        exclusivity = model.exclusivity
        lease = model.lease
        ttl = model.ttl
        claimRetention = model.claimRetention
        mount = model.mount
        directory = model.directory
        tunings += model.jobs
    }

    override fun assemble(): JobsConfiguration {
        val model = JobsModel(
            zone = zone,
            parallelism = parallelism,
            maxJobs = maxJobs,
            failureThreshold = failureThreshold,
            defaultTimeout = defaultTimeout,
            drainTimeout = drainTimeout,
            exclusivity = exclusivity,
            lease = lease,
            ttl = ttl,
            claimRetention = claimRetention,
            mount = mount,
            directory = directory,
            describedJobs = tunings.toMap(),
        )
        return JobsConfiguration(
            model = model,
            declared = definitions,
            needed = needed,
            indicator = indicator,
            impact = impact,
        )
    }

    /**
     * The defaults of the description.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The name of the lease, the directory and the health indicator unless told otherwise.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_NAME: String = "jobs"
    }
}
