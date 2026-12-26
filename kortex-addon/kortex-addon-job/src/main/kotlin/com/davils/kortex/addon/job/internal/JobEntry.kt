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

import com.davils.kaddon.core.addon.AddonId
import com.davils.kontinuity.core.Environment
import com.davils.kontinuity.core.Stage
import com.davils.kontinuity.retry.retry
import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.addon.job.JobDefinition
import com.davils.kortex.addon.job.JobHandle
import com.davils.kortex.addon.job.JobRefusal
import com.davils.kortex.addon.job.JobScope
import com.davils.kortex.addon.job.JobStatus
import com.davils.kortex.addon.job.JobTuningModel
import com.davils.kortex.addon.job.Limits
import com.davils.kron.core.JobContext
import com.davils.kron.core.JobRun
import com.davils.kron.core.JobState
import com.davils.kron.core.job.Overlap
import com.davils.kron.core.trigger.Trigger
import com.davils.kron.core.trigger.cron
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Duration
import kotlin.time.Instant

internal class JobEntry(
    override val definition: JobDefinition,
    override val origin: AddonId,
    val isContributed: Boolean,
    environment: Environment,
    private val operations: JobOperations,
) : JobHandle {
    private val retrying: Stage? = definition.work.retry?.let { config ->
        retry(name = instanceNameOf(definition.id), config = config, environment = environment)
    }
    private val stages: List<Stage> = listOfNotNull(retrying) + definition.stages
    private val serial: Mutex = Mutex()
    private val shown: MutableStateFlow<JobStatus> = MutableStateFlow(JobStatus.Pending)
    private val ran: MutableStateFlow<JobRun?> = MutableStateFlow(null)
    private val taken: MutableStateFlow<Set<Instant>> = MutableStateFlow(emptySet())
    private val asked: MutableStateFlow<Int> = MutableStateFlow(0)
    private val held: MutableStateFlow<Boolean> = MutableStateFlow(false)
    private val tuned: MutableStateFlow<JobTuningModel> = MutableStateFlow(JobTuningModel())

    override val status: StateFlow<JobStatus> = shown.asStateFlow()

    override val lastRun: StateFlow<JobRun?> = ran.asStateFlow()

    var placement: Placement? = null

    var tuning: JobTuningModel
        get() = tuned.value
        set(value) {
            tuned.value = value
        }

    val isPaused: Boolean get() = held.value || tuning.isPaused

    val trigger: Trigger
        get() {
            val replaced = tuning.cron?.let(::cronOf) ?: return definition.trigger
            return cron(replaced)
        }

    val isRepeating: Boolean get() = trigger is Trigger.Cron || trigger is Trigger.Every

    fun timeoutOf(default: Duration): Duration {
        val found = tuning.timeout ?: definition.timeout ?: default
        if (definition.overlap == Overlap.Skip) return found
        return found.coerceAtMost(Limits.MAX_WAITING_TIMEOUT)
    }

    fun hold(isHeld: Boolean) {
        held.value = isHeld
        apply()
    }

    fun apply() {
        placement?.hold(isPaused)
    }

    fun rest(status: JobStatus) {
        placement = null
        shown.value = status
    }

    fun follow(state: JobState) {
        shown.value = statusOf(state)
    }

    fun ask() {
        asked.update { count -> count + 1 }
        placement?.runNow()
    }

    fun isAdmitted(run: JobContext): Boolean {
        val isUnplanned = run.scheduledAt == run.firedAt
        val isAsked = isUnplanned && asked.getAndUpdate { count -> (count - 1).coerceAtLeast(0) } > 0
        return isAsked || !isPaused
    }

    fun take(scheduledAt: Instant) {
        taken.update { found -> found + scheduledAt }
    }

    fun ended(run: JobRun) {
        val isTaken = run.scheduledAt in taken.getAndUpdate { found -> found - run.scheduledAt }
        if (!isTaken) ran.value = run
    }

    suspend fun guarded(block: suspend () -> Unit) {
        if (definition.overlap == Overlap.Concurrent) return block()
        serial.withLock { block() }
    }

    suspend fun act(scope: JobScope) {
        val action = definition.work.action ?: return
        val inner: suspend () -> Unit = { scope.action() }
        val wrapped = stages.foldRight(inner) { stage, next -> suspend { stage.execute(next) } }
        wrapped()
    }

    override suspend fun pause(): Outcome<Unit, JobRefusal> = operations.pause(this)

    override suspend fun resume(): Outcome<Unit, JobRefusal> = operations.resume(this)

    override suspend fun runNow(): Outcome<Unit, JobRefusal> = operations.runNow(this)

    override suspend fun cancel(): Outcome<Unit, JobRefusal> = operations.cancel(this)

    override fun toString(): String = "JobHandle(${definition.id}, origin=$origin, status=${status.value})"
}
