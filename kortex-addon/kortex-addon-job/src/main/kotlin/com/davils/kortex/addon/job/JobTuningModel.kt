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

import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.addon.job.internal.between
import com.davils.kortex.addon.job.internal.cron
import com.davils.kortex.addon.job.internal.shown
import com.davils.kortex.core.configuration.DurationText
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.time.Duration

/**
 * What a [JobsModel] changes about one job, on every instance and while the service runs.
 *
 * Immutable and thread-safe.
 *
 * @property isEnabled whether the job is scheduled at all; a job that is switched on again begins anew.
 * @property isPaused whether the job is paused, so that it runs only when asked to through [JobHandle.runNow].
 * @property cron a cron expression that replaces the trigger of the job, or `null` to keep it.
 * @property timeout how long a run takes at most, or `null` to keep what the job says.
 * @since 1.0.0
 */
@Serializable
public class JobTuningModel(
    @SerialName("enabled")
    public val isEnabled: Boolean = true,
    @SerialName("paused")
    public val isPaused: Boolean = false,
    public val cron: String? = null,
    @Serializable(with = DurationText::class)
    public val timeout: Duration? = null,
) : Validatable {
    private val facts: List<Any?> get() = listOf(isEnabled, isPaused, cron, timeout)

    /**
     * Requires every value of the tuning to be one the start accepts.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        cron(::cron, cron)
        timeout?.let { found -> between(property = ::timeout, duration = found, range = Limits.timeouts) }
    }

    /**
     * Compares the tuning.
     *
     * @param other the other object.
     * @return `true` if [other] is the same tuning.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is JobTuningModel && facts == other.facts

    /**
     * Hashes the tuning.
     *
     * @return the hash code.
     * @since 1.0.0
     */
    override fun hashCode(): Int = facts.hashCode()

    /**
     * Shows the tuning, never a secret.
     *
     * @return the tuning as text.
     * @since 1.0.0
     */
    override fun toString(): String =
        "JobTuningModel(isEnabled=$isEnabled, isPaused=$isPaused, cron=${shown(cron)}, timeout=${timeout ?: "none"})"
}
