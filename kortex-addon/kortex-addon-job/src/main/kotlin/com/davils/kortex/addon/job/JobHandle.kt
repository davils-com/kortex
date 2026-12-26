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

import com.davils.kaddon.core.addon.AddonId
import com.davils.kore.core.outcome.Outcome
import com.davils.kron.core.JobRun
import kotlinx.coroutines.flow.StateFlow

/**
 * A job of [Jobs], to watch and to operate it. What it changes holds for this instance until it stops; the section
 * `jobs` pauses or disables a job on every instance.
 *
 * Thread-safe.
 *
 * @since 1.0.0
 */
public interface JobHandle {
    /**
     * The description of the job.
     *
     * @since 1.0.0
     */
    public val definition: JobDefinition

    /**
     * The addon that contributed the job, or [Jobs] itself for a job of the application.
     *
     * @since 1.0.0
     */
    public val origin: AddonId

    /**
     * What the job does on this instance.
     *
     * @since 1.0.0
     */
    public val status: StateFlow<JobStatus>

    /**
     * The last run on this instance, or `null` before the first one.
     *
     * @since 1.0.0
     */
    public val lastRun: StateFlow<JobRun?>

    /**
     * Pauses the job. A run in flight goes on.
     *
     * @return nothing, or why it was refused.
     * @since 1.0.0
     */
    public suspend fun pause(): Outcome<Unit, JobRefusal>

    /**
     * Resumes the job with its next regular run; what was due in between is not caught up. A pause of the configuration
     * stays.
     *
     * @return nothing, or why it was refused.
     * @since 1.0.0
     */
    public suspend fun resume(): Outcome<Unit, JobRefusal>

    /**
     * Runs the job once in addition, also while it is paused. The rules for overlapping runs hold.
     *
     * @return nothing, or why it was refused: only the instance that leads runs an exclusive job.
     * @since 1.0.0
     */
    public suspend fun runNow(): Outcome<Unit, JobRefusal>

    /**
     * Removes the job from this instance, and the state of an exclusive job when this instance leads. A run in flight
     * goes on.
     *
     * @return nothing, or why it was refused.
     * @since 1.0.0
     */
    public suspend fun cancel(): Outcome<Unit, JobRefusal>
}
