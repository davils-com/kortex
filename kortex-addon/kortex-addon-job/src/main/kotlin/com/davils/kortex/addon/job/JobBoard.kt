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

import com.davils.kore.core.outcome.Outcome
import com.davils.kron.core.JobId
import kotlinx.coroutines.flow.StateFlow

/**
 * The instance of [Jobs]: every job of the service, to list, to schedule and to operate them.
 *
 * Thread-safe.
 *
 * @since 1.0.0
 */
public interface JobBoard {
    /**
     * The jobs of the service.
     *
     * @since 1.0.0
     */
    public val jobs: StateFlow<List<JobHandle>>

    /**
     * Whether this instance runs the exclusive jobs.
     *
     * @since 1.0.0
     */
    public val leading: StateFlow<Boolean>

    /**
     * Finds a job.
     *
     * @param id the id of the job.
     * @return the job, or `null` if there is none.
     * @since 1.0.0
     */
    public operator fun get(id: JobId): JobHandle?

    /**
     * Schedules a further job on this instance. An exclusive job has to be scheduled on every instance, because any of
     * them may lead.
     *
     * @param definition the job, such as from [jobDefinition].
     * @return the job, or why it was refused.
     * @since 1.0.0
     */
    public suspend fun schedule(definition: JobDefinition): Outcome<JobHandle, JobRefusal>
}
