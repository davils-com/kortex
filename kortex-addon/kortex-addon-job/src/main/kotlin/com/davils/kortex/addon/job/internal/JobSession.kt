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
import com.davils.kaddon.core.addon.AddonId
import com.davils.kaddon.core.extension.Extension
import com.davils.kontinuity.core.Environment
import com.davils.kontinuity.core.environment
import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.addon.job.JobBoard
import com.davils.kortex.addon.job.JobDefinition
import com.davils.kortex.addon.job.JobHandle
import com.davils.kortex.addon.job.JobRefusal
import com.davils.kortex.addon.job.JobStatus
import com.davils.kortex.addon.job.JobTuningModel
import com.davils.kortex.addon.job.JobsEvent
import com.davils.kortex.addon.job.JobsModel
import com.davils.kron.core.ClockDisruption
import com.davils.kron.core.JobId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Duration

internal class JobSession(
    private val context: AddonContext,
    private val settings: JobsModel,
    private val signals: JobSignals,
    private val isCoordinated: Boolean,
) : JobBoard, JobOperations {
    private val resilience: Environment = environment {
        timeSource = context.timeSource
        tracer = context.tracer
        entropy(context.entropy)
        events(context.events)
        meters(context.meters)
        scope(context.scope)
        logging { logger = context.logger }
    }
    private val guard: Mutex = Mutex()
    private val entries: MutableStateFlow<List<JobEntry>> = MutableStateFlow(emptyList())
    private val led: MutableStateFlow<Boolean> = MutableStateFlow(false)
    private val shared: MutableStateFlow<Lane?> = MutableStateFlow(null)
    private val exclusive: MutableStateFlow<Lane?> = MutableStateFlow(null)
    private val closed: MutableStateFlow<Boolean> = MutableStateFlow(false)
    private var tunings: Map<String, JobTuningModel> = settings.jobs
    private var unmatched: Set<String> = emptySet()

    override val jobs: StateFlow<List<JobEntry>> = entries.asStateFlow()

    override val leading: StateFlow<Boolean> = led.asStateFlow()

    val lanes: List<Lane> get() = listOfNotNull(shared.value, exclusive.value)

    override fun get(id: JobId): JobEntry? = entries.value.firstOrNull { entry -> entry.definition.id == id }

    override suspend fun schedule(definition: JobDefinition): Outcome<JobHandle, JobRefusal> = guard.withLock {
        admitted(definition = definition, origin = context.id, isContributed = false)
    }

    suspend fun share(lane: Lane) {
        guard.withLock {
            shared.value = lane
            entries.value.forEach { entry -> place(entry) }
            match()
        }
    }

    suspend fun lead(lane: Lane) {
        guard.withLock {
            exclusive.value = lane
            led.value = true
            entries.value.filter { entry -> entry.definition.isExclusive }.forEach { entry -> place(entry) }
        }
    }

    suspend fun follow() {
        guard.withLock {
            exclusive.value = null
            led.value = false
            entries.value.filter { entry -> entry.definition.isExclusive }.forEach { entry -> place(entry) }
        }
    }

    suspend fun retry() {
        guard.withLock {
            entries.value.filter { entry -> entry.status.value == JobStatus.Pending }.forEach { entry -> place(entry) }
        }
    }

    suspend fun tune(next: Map<String, JobTuningModel>) {
        guard.withLock {
            tunings = next
            entries.value.forEach { entry -> tune(entry) }
            match()
        }
    }

    suspend fun offer(found: List<Extension<JobDefinition>>) {
        guard.withLock {
            val offered = found.map { extension -> extension.value }
            val withdrawn = entries.value.filter { entry -> entry.isContributed && entry.definition !in offered }
            withdrawn.forEach { entry -> remove(entry) }
            signals.offered(offered.map { definition -> definition.id }.toSet())
            val known = entries.value.map { entry -> entry.definition }
            val fresh = found.filter { extension -> extension.value !in known }
            fresh.forEach { extension -> offer(extension) }
        }
    }

    suspend fun jumped(delta: Duration) {
        signals.send(JobsEvent.ClockJumped(delta))
        lanes.forEach { lane -> lane.reconcile(ClockDisruption.Jumped(delta)) }
    }

    suspend fun shut() {
        guard.withLock { closed.value = true }
        lanes.forEach(Lane::stop)
    }

    override suspend fun pause(entry: JobEntry): Outcome<Unit, JobRefusal> = operated(entry) { entry.hold(true) }

    override suspend fun resume(entry: JobEntry): Outcome<Unit, JobRefusal> = operated(entry) { entry.hold(false) }

    override suspend fun runNow(entry: JobEntry): Outcome<Unit, JobRefusal> = guard.withLock {
        val disabled = JobRefusal.Disabled.takeUnless { entry.tuning.isEnabled }
        val absent = JobRefusal.Standby.takeIf { entry.placement == null }
        val completed = JobRefusal.Completed.takeIf { entry.status.value == JobStatus.Completed }
        val refusal = refusalOf(entry) ?: disabled ?: absent ?: completed
        if (refusal == null) entry.ask()
        refusal?.let { found -> Outcome.Failure(found) } ?: Outcome.Success(Unit)
    }

    override suspend fun cancel(entry: JobEntry): Outcome<Unit, JobRefusal> = operated(entry) { remove(entry) }

    override fun toString(): String = "JobBoard(jobs=${entries.value.size}, leading=${led.value})"

    private suspend fun operated(entry: JobEntry, block: suspend () -> Unit): Outcome<Unit, JobRefusal> =
        guard.withLock {
            val refusal = refusalOf(entry)
            if (refusal == null) block()
            refusal?.let { found -> Outcome.Failure(found) } ?: Outcome.Success(Unit)
        }

    private fun refusalOf(entry: JobEntry): JobRefusal? {
        val stopped = JobRefusal.Closed.takeIf { closed.value }
        return stopped ?: JobRefusal.Unknown.takeIf { entry !in entries.value }
    }

    private suspend fun offer(extension: Extension<JobDefinition>) {
        val definition = extension.value
        val admitted = admitted(definition = definition, origin = extension.addon, isContributed = true)
        if (admitted is Outcome.Failure) signals.refused(JobsEvent.Refused(definition.id, admitted.failure))
    }

    private suspend fun admitted(
        definition: JobDefinition,
        origin: AddonId,
        isContributed: Boolean,
    ): Outcome<JobHandle, JobRefusal> {
        val refusal = refusalOf(definition)
        if (refusal != null) return Outcome.Failure(refusal)
        val entry = JobEntry(
            definition = definition,
            origin = origin,
            isContributed = isContributed,
            environment = resilience,
            operations = this,
        )
        entry.tuning = tunings[definition.id.value] ?: JobTuningModel()
        entries.update { found -> found + entry }
        place(entry)
        return Outcome.Success(entry)
    }

    private fun refusalOf(definition: JobDefinition): JobRefusal? {
        val stopped = JobRefusal.Closed.takeIf { closed.value }
        val duplicate = JobRefusal.Duplicate.takeIf { get(definition.id) != null }
        val full = JobRefusal.Full.takeIf { entries.value.size >= settings.maxJobs }
        val isAlone = definition.isExclusive && !isCoordinated
        return stopped ?: duplicate ?: full ?: JobRefusal.Uncoordinated.takeIf { isAlone }
    }

    private suspend fun place(entry: JobEntry) {
        val isExclusive = entry.definition.isExclusive
        val lane = exclusive.value.takeIf { isExclusive } ?: shared.value.takeUnless { isExclusive }
        val standby = JobStatus.Standby.takeIf { isExclusive && lane == null && shared.value != null }
        val resting = JobStatus.Disabled.takeUnless { entry.tuning.isEnabled } ?: standby
        val isPlaced = resting == null && !closed.value
        entry.rest(resting ?: JobStatus.Pending)
        if (isPlaced) entry.placement = lane?.place(entry)
        if (entry.isPaused) entry.apply()
    }

    private suspend fun remove(entry: JobEntry) {
        entries.update { found -> found - entry }
        entry.placement?.end(isForgotten = true)
        entry.rest(JobStatus.Completed)
    }

    private suspend fun tune(entry: JobEntry) {
        val previous = entry.tuning
        val next = tunings[entry.definition.id.value] ?: JobTuningModel()
        if (previous == next) return
        val isSwitchedOff = previous.isEnabled && !next.isEnabled
        val isForgotten = isSwitchedOff && entry.isRepeating
        entry.tuning = next
        signals.send(JobsEvent.Tuned(entry.definition.id, next))
        if (previous.isScheduledAs(next)) return entry.apply()
        entry.placement?.end(isForgotten)
        place(entry)
    }

    private fun JobTuningModel.isScheduledAs(other: JobTuningModel): Boolean =
        listOf(isEnabled, cron, timeout) == listOf(other.isEnabled, other.cron, other.timeout)

    private fun match() {
        val ids = entries.value.map { entry -> entry.definition.id.value }
        val missing = tunings.keys - ids.toSet()
        (missing - unmatched).forEach { name -> signals.send(JobsEvent.Unmatched(name)) }
        unmatched = missing
    }
}
