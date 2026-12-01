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

import com.davils.kron.core.JobContext
import com.davils.kron.core.JobId
import com.davils.kron.core.job.JobBuilder
import com.davils.kron.core.trigger.Trigger

/**
 * A job the plugin [Scheduling] schedules when the service starts, declared in its configuration or contributed by
 * another plugin under [ScheduledJobs].
 *
 * Immutable and thread-safe as long as [options] and [action] are.
 *
 * @property id the id of the job; a coordinated job has an id of at most [MAX_COORDINATED_ID_LENGTH] characters.
 * @property trigger when the job fires.
 * @property isCoordinated whether the job runs on the instance that leads the scheduler only, each fire at most once,
 * when the scheduler coordinates; a job that is not coordinated runs on every instance.
 * @property options the options of kron for the job, such as overlap, misfire, timeout and jitter.
 * @property action what the job does; it runs in the scope of the scheduler.
 * @since 1.0.0
 */
public class JobDefinition(
    public val id: JobId,
    public val trigger: Trigger,
    public val isCoordinated: Boolean = true,
    public val options: JobBuilder.() -> Unit = {},
    public val action: suspend JobContext.() -> Unit,
) {
    override fun toString(): String = "JobDefinition(${id.value}, coordinated=$isCoordinated)"

    /**
     * The limits of a job definition.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The longest id of a coordinated job, so that the keys of its claims and its record fit the coordination.
         *
         * @since 1.0.0
         */
        public const val MAX_COORDINATED_ID_LENGTH: Int = 112
    }
}
