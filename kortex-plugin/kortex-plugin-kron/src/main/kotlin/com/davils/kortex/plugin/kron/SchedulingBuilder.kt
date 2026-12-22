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

import com.davils.kollect.core.health.Impact
import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.kron.core.JobContext
import com.davils.kron.core.JobId
import com.davils.kron.core.SchedulerBuilder
import com.davils.kron.core.SchedulerLimits
import com.davils.kron.core.job.JobBuilder
import com.davils.kron.core.trigger.Trigger
import kotlinx.datetime.TimeZone
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.seconds

/**
 * Describes the scheduler of a service and the jobs it schedules when the service starts.
 *
 * ```
 * install(Scheduling) {
 *     zone = TimeZoneContext.System.get("Europe/Berlin")
 *     job(JobId("nightly-report"), cron(nightly)) { report() }
 *     job(JobId("cache-refresh"), every(5.minutes), isCoordinated = false) { refresh() }
 * }
 * ```
 *
 * The clock, the time source, the randomness of the jitter and the telemetry come from the pipeline of the service;
 * the zone is UTC unless another one is set, never the zone of the system. Not thread-safe: a builder is filled by one
 * caller and sealed by its evaluation, after which every setter throws.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class SchedulingBuilder internal constructor() : ValidatingBuilder<SchedulingConfiguration>() {
    private val jobs: MutableList<JobDefinition> = mutableListOf()

    override val subject: String get() = "scheduling"

    /**
     * The name of the scheduler, a valid job id of kron of at most [MAX_NAME_LENGTH] characters; it names the lease
     * of a coordinated scheduler. `default` by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var name: String = SchedulerBuilder.DEFAULT_NAME
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The zone of the cron triggers that name none; UTC by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var zone: TimeZone = TimeZone.UTC
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How many runs may be in flight at once; at least 1.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var parallelism: Int = SchedulerBuilder.DEFAULT_PARALLELISM
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * After how many failed runs in a row a job degrades the health of the scheduler; at least 1.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var failureThreshold: Int = SchedulerBuilder.DEFAULT_FAILURE_THRESHOLD
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How many jobs the scheduler holds at most; at least 1.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var maxJobs: Int = SchedulerLimits.DEFAULT_MAX_JOBS
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How many events the local flow of the scheduler buffers; at least 1.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var eventCapacity: Int = SchedulerBuilder.DEFAULT_EVENT_CAPACITY
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long the shutdown lets the runs in flight finish; positive and at most [MAX_DRAIN_TIMEOUT].
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var drainTimeout: Duration = DEFAULT_DRAIN_TIMEOUT
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The name of the health indicator of the scheduler; `scheduling` by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var indicator: String = DEFAULT_INDICATOR
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How far failing jobs pull the readiness of the service down; [Impact.Degrading] by default, so that a failing
     * job never takes a service out of its load balancer.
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
     * Whether the coordinated jobs run on one instance only; [CoordinationMode.AUTOMATIC] by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var coordination: CoordinationMode = CoordinationMode.AUTOMATIC
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long the lead of a coordinated scheduler outlives an instance that stopped renewing it, between
     * [MIN_LEADERSHIP] and [MAX_LEADERSHIP]. A fire that falls due while the lead changes hands may be missed for up
     * to this long; the misfire policy of the job decides whether it runs late.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var leadership: Duration = DEFAULT_LEADERSHIP
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long the claim of a fire is kept, between [MIN_RETENTION] and [MAX_RETENTION]; it must outlast the time
     * between the clocks of two instances, so that no instance claims a fire again.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var claimRetention: Duration = DEFAULT_RETENTION
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Declares a job the scheduler schedules when the service starts.
     *
     * @param id the id of the job.
     * @param trigger when the job fires.
     * @param isCoordinated whether the job runs on the leading instance only, each fire at most once.
     * @param options the options of kron for the job.
     * @param action what the job does.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun job(
        id: JobId,
        trigger: Trigger,
        isCoordinated: Boolean = true,
        options: JobBuilder.() -> Unit = {},
        action: suspend JobContext.() -> Unit,
    ) {
        checkOpen()
        jobs += JobDefinition(
            id = id,
            trigger = trigger,
            isCoordinated = isCoordinated,
            options = options,
            action = action,
        )
    }

    override fun assemble(): SchedulingConfiguration = SchedulingConfiguration(
        name = name,
        zone = zone,
        parallelism = parallelism,
        failureThreshold = failureThreshold,
        maxJobs = maxJobs,
        eventCapacity = eventCapacity,
        drainTimeout = drainTimeout,
        indicator = indicator,
        impact = impact,
        coordination = coordination,
        leadership = leadership,
        claimRetention = claimRetention,
        jobs = jobs.toList(),
    )

    /**
     * The defaults and limits of the plugin.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The longest name of a scheduler.
         *
         * @since 1.0.0
         */
        public const val MAX_NAME_LENGTH: Int = 118

        /**
         * The name of the health indicator unless another one is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_INDICATOR: String = "scheduling"

        /**
         * The drain timeout unless another one is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_DRAIN_TIMEOUT: Duration = 30.seconds

        /**
         * The longest drain timeout.
         *
         * @since 1.0.0
         */
        public val MAX_DRAIN_TIMEOUT: Duration = 300.seconds

        /**
         * The leadership unless another one is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_LEADERSHIP: Duration = 15.seconds

        /**
         * The shortest leadership.
         *
         * @since 1.0.0
         */
        public val MIN_LEADERSHIP: Duration = 2.seconds

        /**
         * The longest leadership.
         *
         * @since 1.0.0
         */
        public val MAX_LEADERSHIP: Duration = 300.seconds

        /**
         * The retention of a claim unless another one is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_RETENTION: Duration = 1.days

        /**
         * The shortest retention of a claim.
         *
         * @since 1.0.0
         */
        public val MIN_RETENTION: Duration = 1.seconds

        /**
         * The longest retention of a claim.
         *
         * @since 1.0.0
         */
        public val MAX_RETENTION: Duration = 30.days
    }
}
