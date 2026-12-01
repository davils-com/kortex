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
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kore.core.validation.violation.ViolationCode
import com.davils.kron.core.JobId
import kotlinx.datetime.TimeZone
import kotlin.reflect.KProperty0
import kotlin.time.Duration

/**
 * The scheduler of a service, as [SchedulingBuilder] describes it.
 *
 * Immutable and thread-safe.
 *
 * @property name the name of the scheduler.
 * @property zone the zone of the cron triggers that name none.
 * @property parallelism how many runs may be in flight at once.
 * @property failureThreshold after how many failed runs in a row a job degrades the health.
 * @property maxJobs how many jobs the scheduler holds at most.
 * @property eventCapacity how many events the local flow buffers.
 * @property drainTimeout how long the shutdown lets runs finish.
 * @property indicator the name of the health indicator.
 * @property impact how far failing jobs pull readiness down.
 * @property coordination whether coordinated jobs run on one instance only.
 * @property leadership how long the lead outlives an instance that stopped renewing it.
 * @property claimRetention how long the claim of a fire is kept.
 * @property jobs the jobs declared in the configuration.
 * @since 1.0.0
 */
public class SchedulingConfiguration internal constructor(
    public val name: String,
    public val zone: TimeZone,
    public val parallelism: Int,
    public val failureThreshold: Int,
    public val maxJobs: Int,
    public val eventCapacity: Int,
    public val drainTimeout: Duration,
    public val indicator: String,
    public val impact: Impact,
    public val coordination: CoordinationMode,
    public val leadership: Duration,
    public val claimRetention: Duration,
    public val jobs: List<JobDefinition>,
) : Validatable {
    override fun ValidationScope.validate() {
        val isNamed = JobId.isValid(name) && name.length <= SchedulingBuilder.MAX_NAME_LENGTH
        if (!isNamed) fail(::name, NAME_MESSAGE, ViolationCodes.INVALID_NAME)
        positive(::parallelism, parallelism)
        positive(::failureThreshold, failureThreshold)
        positive(::maxJobs, maxJobs)
        positive(::eventCapacity, eventCapacity)
        val isDrainValid = drainTimeout.isPositive() && drainTimeout <= SchedulingBuilder.MAX_DRAIN_TIMEOUT
        if (!isDrainValid) fail(::drainTimeout, DRAIN_MESSAGE, ViolationCodes.OUT_OF_RANGE)
        val isLeadershipValid = leadership in SchedulingBuilder.MIN_LEADERSHIP..SchedulingBuilder.MAX_LEADERSHIP
        if (!isLeadershipValid) fail(::leadership, RANGE_MESSAGE, ViolationCodes.OUT_OF_RANGE)
        val isRetentionValid = claimRetention in SchedulingBuilder.MIN_RETENTION..SchedulingBuilder.MAX_RETENTION
        if (!isRetentionValid) fail(::claimRetention, RANGE_MESSAGE, ViolationCodes.OUT_OF_RANGE)
        if (!indicators.matches(indicator)) fail(::indicator, INDICATOR_MESSAGE, ViolationCodes.INVALID_INDICATOR)
        checkJobs()
    }

    override fun toString(): String =
        "SchedulingConfiguration(name=$name, zone=$zone, coordination=$coordination, jobs=${jobs.size})"

    private fun ValidationScope.checkJobs() {
        val ids = jobs.map { job -> job.id }
        if (ids.size != ids.toSet().size) fail(::jobs, "name a job more than once", ViolationCode.DUPLICATE)
        val isCoordinating = coordination != CoordinationMode.LOCAL
        val isTooLong = jobs.any { job ->
            job.isCoordinated &&
                job.id.value.length > JobDefinition.MAX_COORDINATED_ID_LENGTH
        }
        if (isCoordinating && isTooLong) fail(::jobs, JOB_MESSAGE, ViolationCodes.INVALID_JOB)
    }

    private fun ValidationScope.positive(property: KProperty0<Int>, value: Int) {
        if (value < 1) fail(property, "must be at least 1", ViolationCodes.OUT_OF_RANGE)
    }

    private companion object {
        private const val NAME_MESSAGE: String = "must be a job id of kron of at most 118 characters"
        private const val DRAIN_MESSAGE: String = "must be positive and at most five minutes"
        private const val RANGE_MESSAGE: String = "is out of its range"
        private const val INDICATOR_MESSAGE: String =
            "must be a lower-case letter, then lower-case letters, digits and _"
        private const val JOB_MESSAGE: String = "name a coordinated job with an id of more than 112 characters"
        private val indicators: Regex = Regex("[a-z][a-z0-9_]{0,62}")
    }
}
