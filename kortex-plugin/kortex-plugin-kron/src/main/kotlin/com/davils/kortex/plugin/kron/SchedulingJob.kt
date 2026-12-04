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

import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.core.configuration.DurationText
import com.davils.kron.core.cron.CronExpression
import com.davils.kron.core.cron.CronParsing
import com.davils.kron.core.job.Misfire
import com.davils.kron.core.job.Overlap
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.time.Duration

/**
 * When and how a job of the section `scheduling` runs; what it does comes from the code through [schedulingSection].
 * Exactly one of [cron] and [every] is set.
 *
 * ```yaml
 * jobs:
 *   cleanup:
 *     cron: "0 3 * * *"
 *     timeout: 10m
 *   report:
 *     every: 15m
 *     coordinated: false
 * ```
 *
 * Immutable and thread-safe.
 *
 * @property cron the cron expression of the job, or `null`.
 * @property every the interval of the job, or `null`.
 * @property initialDelay the wait before the first run of an interval.
 * @property isCoordinated whether the job runs on the leading instance only, written as `coordinated`.
 * @property overlap what a fire does while the previous run still runs.
 * @property misfire what a fire that was missed does.
 * @property timeout how long a run may take, or `null` for no limit.
 * @property jitter the most a fire is moved at random.
 * @property isEnabled whether the job is scheduled, written as `enabled`.
 * @since 1.0.0
 */
@Serializable
public class SchedulingJob(
    public val cron: String? = null,
    @Serializable(with = DurationText::class)
    public val every: Duration? = null,
    @Serializable(with = DurationText::class)
    public val initialDelay: Duration = Duration.ZERO,
    @SerialName("coordinated")
    public val isCoordinated: Boolean = true,
    public val overlap: Overlap = Overlap.Skip,
    public val misfire: Misfire = Misfire.RunOnce,
    @Serializable(with = DurationText::class)
    public val timeout: Duration? = null,
    @Serializable(with = DurationText::class)
    public val jitter: Duration = Duration.ZERO,
    @SerialName("enabled")
    public val isEnabled: Boolean = true,
) : Validatable {
    private val facts: List<Any?>
        get() = listOf(
            cron,
            every,
            initialDelay,
            isCoordinated,
            overlap,
            misfire,
            timeout,
            jitter,
            isEnabled,
        )

    /**
     * Requires exactly one trigger and a cron expression kron reads.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        val triggers = listOfNotNull(cron, every)
        if (triggers.size != 1) fail("must set exactly one of cron and every", ViolationCodes.INVALID_JOB)
        val isReadable = cron?.let { text -> CronExpression.parse(text) is CronParsing.Parsed } != false
        if (!isReadable) fail(::cron, "must be a cron expression", ViolationCodes.INVALID_JOB)
    }

    /**
     * Compares the section.
     *
     * @param other the other object.
     * @return `true` if [other] is the same section.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is SchedulingJob && facts == other.facts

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
    override fun toString(): String =
        "SchedulingJob(cron=${cron ?: "none"}, every=${every ?: "none"}, initialDelay=$initialDelay, " +
            "isCoordinated=$isCoordinated, overlap=$overlap, misfire=$misfire, timeout=${timeout ?: "none"}, " +
            "jitter=$jitter, isEnabled=$isEnabled)"
}
