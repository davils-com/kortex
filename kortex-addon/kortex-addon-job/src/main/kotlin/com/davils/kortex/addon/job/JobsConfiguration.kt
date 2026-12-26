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

import com.davils.kaddon.core.addon.Addon
import com.davils.kollect.core.health.Impact
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.addon.job.internal.indicator

/**
 * The checked description of [Jobs].
 *
 * Immutable and thread-safe.
 *
 * @property model what the section `jobs` can say.
 * @param declared the jobs of the application.
 * @param needed the addons the jobs use.
 * @property indicator the name of the health indicator.
 * @property impact what a job that fails again and again does to the service.
 * @since 1.0.0
 */
public class JobsConfiguration internal constructor(
    public val model: JobsModel,
    declared: List<JobDefinition>,
    needed: List<Addon<*, *, *>>,
    public val indicator: String,
    public val impact: Impact,
) : Validatable {
    /**
     * The jobs of the application.
     *
     * @since 1.0.0
     */
    public val definitions: List<JobDefinition> = declared.immutableList()

    internal val uses: List<Addon<*, *, *>> = needed.immutableList()

    /**
     * Requires a valid [model], valid jobs with ids of their own and no more of them than it allows.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        with(model) { validate() }
        indicator(::indicator, indicator)
        val isUnique = definitions.distinctBy { definition -> definition.id }.size == definitions.size
        if (!isUnique) fail(::definitions, "must not hold an id twice", ViolationCodes.DUPLICATE_JOB)
        val isFitting = definitions.size <= model.maxJobs
        if (!isFitting) fail(::definitions, "must not be more than ${model.maxJobs}", ViolationCodes.TOO_MANY_JOBS)
        within(::definitions) { definitions.forEach { definition -> with(definition) { validate() } } }
    }

    /**
     * Shows the description.
     *
     * @return the configuration as text.
     * @since 1.0.0
     */
    override fun toString(): String =
        "JobsConfiguration($model, definitions=${definitions.map { definition -> definition.id }})"
}
