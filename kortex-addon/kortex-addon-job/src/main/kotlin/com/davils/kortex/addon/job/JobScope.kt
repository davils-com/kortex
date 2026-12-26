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
import com.davils.kaddon.core.addon.AddonLookup
import com.davils.kortex.core.coordination.Fence
import com.davils.kron.core.JobContext
import com.davils.kron.core.JobId
import com.davils.kron.core.JobRun
import kotlin.time.Instant

/**
 * What the action of a job knows about its run.
 *
 * @param context the run, as kron describes it.
 * @param addons the addons of the service.
 * @property fence the fence of the term in which an exclusive job runs, or `null` for a job of every instance. It grows
 * with every term: a store that refuses a write with a smaller fence than the last one is safe from an instance that
 * was paused and still believes to lead.
 * @since 1.0.0
 */
public class JobScope internal constructor(
    context: JobContext,
    private val addons: AddonLookup,
    public val fence: Fence?,
) {
    /**
     * The id of the job.
     *
     * @since 1.0.0
     */
    public val id: JobId = context.id

    /**
     * When the run was due.
     *
     * @since 1.0.0
     */
    public val scheduledAt: Instant = context.scheduledAt

    /**
     * When the run was handed to the workers.
     *
     * @since 1.0.0
     */
    public val firedAt: Instant = context.firedAt

    /**
     * The last run of the job on this instance, or `null` for the first one.
     *
     * @since 1.0.0
     */
    public val lastRun: JobRun? = context.lastRun

    /**
     * Returns the instance of [addon]. An addon a job needs belongs into [JobsBuilder.uses], so that it outlives the
     * runs.
     *
     * @param I the instance of the addon.
     * @param addon the addon.
     * @return its instance, or `null` when it is not installed or does not run.
     * @since 1.0.0
     */
    public fun <I : Any> addon(addon: Addon<*, *, I>): I? = addons.find(addon)

    /**
     * Shows the run.
     *
     * @return the run as text.
     * @since 1.0.0
     */
    override fun toString(): String = "JobScope($id, scheduledAt=$scheduledAt, fence=${fence?.token ?: "none"})"
}
