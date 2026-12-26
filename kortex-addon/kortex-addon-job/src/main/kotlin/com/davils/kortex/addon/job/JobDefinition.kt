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

import com.davils.kontinuity.core.Stage
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.addon.job.internal.JobTiming
import com.davils.kortex.addon.job.internal.JobWork
import com.davils.kortex.addon.job.internal.between
import com.davils.kortex.addon.job.internal.exclusive
import com.davils.kortex.addon.job.internal.interval
import com.davils.kron.core.JobId
import com.davils.kron.core.job.Misfire
import com.davils.kron.core.job.Overlap
import com.davils.kron.core.trigger.Trigger
import kotlin.time.Duration

/**
 * A job of [Jobs]: when it runs, where, and what it does. [JobsBuilder.job] and [jobDefinition] create it.
 *
 * Immutable and thread-safe.
 *
 * @property id the id of the job.
 * @property trigger when it runs.
 * @property isExclusive whether one instance of the service runs it.
 * @param timing the durations of the job.
 * @property overlap what happens when a run is due while one is in flight.
 * @property misfire what happens to a run that is too late.
 * @property work what the job does.
 * @since 1.0.0
 */
public class JobDefinition internal constructor(
    public val id: JobId,
    public val trigger: Trigger,
    public val isExclusive: Boolean,
    timing: JobTiming,
    public val overlap: Overlap,
    public val misfire: Misfire,
    internal val work: JobWork,
) : Validatable {
    /**
     * How late a run may start before it counts as missed.
     *
     * @since 1.0.0
     */
    public val misfireThreshold: Duration = timing.misfireThreshold

    /**
     * How much later than due a run may start, at random.
     *
     * @since 1.0.0
     */
    public val jitter: Duration = timing.jitter

    /**
     * How long a run waits at most before it starts.
     *
     * @since 1.0.0
     */
    public val maxWait: Duration = timing.maxWait

    /**
     * How long a run takes at most, or `null` for the default of the service.
     *
     * @since 1.0.0
     */
    public val timeout: Duration? = timing.timeout

    /**
     * The stages that protect the action.
     *
     * @since 1.0.0
     */
    public val stages: List<Stage> = work.stages.immutableList()

    /**
     * Requires an action, a trigger that kron accepts and every duration in its range.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        within(::trigger) { with(trigger) { validate() } }
        interval(::trigger, trigger)
        exclusive(property = ::id, id = id, isExclusive = isExclusive)
        between(property = ::misfireThreshold, duration = misfireThreshold, range = Limits.waits)
        between(property = ::jitter, duration = jitter, range = Duration.ZERO..Limits.MAX_JITTER)
        between(property = ::maxWait, duration = maxWait, range = Limits.waits)
        timeout?.let { found -> between(property = ::timeout, duration = found, range = Limits.timeouts) }
        if (work.action == null) fail(::work, "needs an action { }", ViolationCodes.MISSING_ACTION)
    }

    /**
     * Shows the job.
     *
     * @return the job as text.
     * @since 1.0.0
     */
    override fun toString(): String = "JobDefinition($id, $trigger, isExclusive=$isExclusive, overlap=$overlap)"
}
