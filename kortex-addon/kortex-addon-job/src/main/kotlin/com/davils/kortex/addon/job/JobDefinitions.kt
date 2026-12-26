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

import com.davils.kaddon.core.extension.ExtensionPoint
import com.davils.kaddon.core.extension.extensionPoint
import com.davils.kron.core.JobId
import com.davils.kron.core.trigger.Trigger

/**
 * The jobs other addons bring to [Jobs]. A job of an addon that is loaded or unloaded while the service runs comes and
 * goes with it. A job that is refused, such as because the application has one of the same id, degrades the health.
 *
 * ```kotlin
 * extend(JobDefinitions, jobDefinition(JobId("ledger-close"), cron("0 2 * * *")) { action { close() } })
 * ```
 *
 * @since 1.0.0
 */
public val JobDefinitions: ExtensionPoint<JobDefinition> = extensionPoint(name = "kortex.jobs.definitions") {
    key { definition -> definition.id.value }
}

/**
 * Describes a job for [JobDefinitions] or [JobBoard.schedule].
 *
 * @param id the id of the job.
 * @param trigger when it runs.
 * @param block describes the job.
 * @return the job.
 * @throws com.davils.kore.core.validation.report.ValidationException if the description is not valid.
 * @since 1.0.0
 */
public fun jobDefinition(id: JobId, trigger: Trigger, block: JobDefinitionBuilder.() -> Unit): JobDefinition {
    val builder = JobDefinitionBuilder(id, trigger)
    builder.block()
    return builder.build()
}
