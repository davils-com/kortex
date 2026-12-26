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

package com.davils.kortex.addon.job.internal

import com.davils.kaddon.core.addon.AddonContext
import com.davils.kollect.core.health.HealthStatus
import com.davils.kortex.addon.job.JobsModel
import com.davils.kron.core.ClockDisruption
import com.davils.kron.core.JobStore
import com.davils.kron.core.ScheduleResult
import com.davils.kron.core.ScheduledJob
import com.davils.kron.core.Scheduler
import com.davils.kron.core.logTo
import com.davils.kron.core.reportFailures
import com.davils.kron.core.scheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration

internal class Lane(
    name: String,
    context: AddonContext,
    private val settings: JobsModel,
    private val runs: JobRuns,
    val records: JobRecords? = null,
) {
    private val parent: Job = context.scope.coroutineContext.job
    private val scope: CoroutineScope = CoroutineScope(context.scope.coroutineContext + SupervisorJob(parent))
    private val engine: Scheduler = scheduler(scope) {
        this.name = name
        zone = settings.timeZone
        store = records ?: JobStore.None
        clock = context.clock
        timeSource = context.timeSource
        entropy = context.entropy
        parallelism = settings.parallelism
        failureThreshold = settings.failureThreshold
        maxJobs = settings.maxJobs
        events = context.events
        meters = context.meters
        tracer = context.tracer
    }

    init {
        val _ = engine.logTo(context.logger, scope)
        val _ = engine.reportFailures(context.failures, scope)
    }

    suspend fun isHealthy(): Boolean = engine.check().status == HealthStatus.Up

    suspend fun place(entry: JobEntry): Placement? {
        val isReadable = records?.fetch(entry.definition.id) != false
        if (!isReadable) return null
        val job = scheduled(entry)
        return job?.let { found -> followed(entry, found) }
    }

    private fun followed(entry: JobEntry, job: ScheduledJob): Placement {
        val follower = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            val _ = launch(start = CoroutineStart.UNDISPATCHED) { job.runs.collect(entry::ended) }
            job.state.collect(entry::follow)
        }
        return Placement(lane = this, job = job, follower = follower)
    }

    suspend fun reconcile(disruption: ClockDisruption) {
        engine.reconcile(disruption)
    }

    fun stop() {
        engine.stop()
    }

    suspend fun drain() {
        engine.drain()
    }

    suspend fun close(grace: Duration): Boolean {
        engine.close()
        scope.cancel()
        return withTimeoutOrNull(grace) { scope.coroutineContext.job.join() } != null
    }

    private suspend fun scheduled(entry: JobEntry): ScheduledJob? {
        val definition = entry.definition
        val result = engine.schedule(
            id = definition.id,
            trigger = entry.trigger,
            configure = {
                overlap = definition.overlap
                misfire = definition.misfire
                misfireThreshold = definition.misfireThreshold
                jitter = definition.jitter
                timeout = entry.timeoutOf(settings.defaultTimeout)
                isPersistent = records != null
            },
        ) { runs.run(entry, this) }
        return (result as? ScheduleResult.Scheduled)?.job
    }

    companion object {
        const val SHARED: String = "jobs"
        const val EXCLUSIVE: String = "jobs.exclusive"
    }
}
