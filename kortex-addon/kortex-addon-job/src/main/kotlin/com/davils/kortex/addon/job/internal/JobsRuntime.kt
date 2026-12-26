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

package com.davils.kortex.addon.job.internal

import com.davils.kaddon.core.addon.AddonContext
import com.davils.kaddon.core.extension.Extensions
import com.davils.katalog.core.FileSystem
import com.davils.kollect.core.health.Health
import com.davils.kollect.core.health.HealthIndicator
import com.davils.kollect.core.health.ReasonCode
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.failure.attempted
import com.davils.kortex.addon.job.JobBoard
import com.davils.kortex.addon.job.JobDefinition
import com.davils.kortex.addon.job.JobsConfiguration
import com.davils.kortex.addon.job.JobsEvent
import com.davils.kortex.addon.job.JobsModel
import com.davils.kortex.addon.job.JobsSection
import com.davils.kortex.core.coordination.Coordination
import com.davils.kortex.core.coordination.Leadership
import com.davils.kortex.core.extension.HeldEvents
import com.davils.kortex.core.extension.StartRefusedException
import com.davils.kortex.core.tuning.TuningSource
import com.davils.kortex.core.tuning.tunable
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

internal class JobsRuntime(
    private val settings: JobsConfiguration,
    private val contributed: Extensions<JobDefinition>,
) : HealthIndicator {
    private val model: JobsModel = settings.model
    private val grace: Duration = model.ttl / GRACE_PARTS
    private val announced: HeldEvents<JobsEvent> = HeldEvents(JobsEvent.TOPIC)
    private val signals: JobSignals = JobSignals(announced)
    private val opened: CompletableDeferred<JobSession> = CompletableDeferred()
    private val coordinating: MutableStateFlow<Coordination?> = MutableStateFlow(null)
    private val campaigning: MutableStateFlow<Job?> = MutableStateFlow(null)

    override suspend fun check(): Health {
        val lanes = opened.await().lanes
        val isBroken = signals.isTroubled || lanes.any { lane -> !lane.isHealthy() }
        return Health.degraded(ReasonCode.StateMatched).takeIf { isBroken } ?: Health.Up
    }

    suspend fun open(context: AddonContext, files: FileSystem?, shared: Coordination?): JobBoard {
        val coordination = files?.let { found -> filesOf(context, found) } ?: shared
        val offered = contributed.values.value.map { extension -> extension.value }
        val isExclusive = (settings.definitions + offered).any { definition -> definition.isExclusive }
        val isAlone = isExclusive && coordination == null
        if (isAlone) throw StartRefusedException(ALONE)
        coordinating.value = coordination
        val session = JobSession(
            context = context,
            settings = model,
            signals = signals,
            isCoordinated = coordination != null,
        )
        settings.definitions.forEach { definition -> val _ = session.schedule(definition) }
        val _ = opened.complete(session)
        return session
    }

    suspend fun begin(context: AddonContext, sources: List<TuningSource>) {
        val session = opened.await()
        announced.follow(context)
        val runs = JobRuns(context = context, signals = signals, term = null)
        session.offer(contributed.values.value)
        session.share(Lane(name = Lane.SHARED, context = context, settings = model, runs = runs))
        val tuned = context.tunable(
            definition = JobsSection.definition,
            baseline = model,
            sources = sources,
            isApplicable = { found -> found.isTunedFrom(model) },
        )
        val _ = context.scope.launch { tuned.value.collect { found -> session.tune(found.jobs) } }
        val _ = context.scope.launch { contributed.values.collect(session::offer) }
        val _ = context.scope.launch { ClockWatch(context, session::jumped).watch() }
        val coordination = coordinating.value ?: return
        campaigning.value = context.scope.launch { campaign(context, session, coordination) }
    }

    suspend fun close(context: AddonContext) {
        val session = opened.await()
        session.shut()
        val lanes = session.lanes
        val drained = withTimeoutOrNull(model.drainTimeout) {
            lanes.forEach { lane -> lane.drain() }
        }
        if (drained == null) signals.interrupted(context, model.drainTimeout)
        campaigning.value?.cancelAndJoin()
        session.lanes.forEach { lane -> val _ = lane.close(grace) }
    }

    private suspend fun filesOf(context: AddonContext, files: FileSystem): Coordination {
        val places = Places(mount = model.mount.orEmpty(), directory = model.directory, lease = model.lease)
        val coordination = FileCoordination(
            files = files,
            places = places,
            timeSource = context.timeSource,
            clock = context.clock,
        )
        val failure = coordination.prepare()
        if (failure != null) throw StartRefusedException("The mount cannot hold the state of the jobs: $failure")
        return coordination
    }

    private suspend fun campaign(context: AddonContext, session: JobSession, coordination: Coordination) {
        val _ = session.jobs.first { entries -> entries.any { entry -> entry.definition.isExclusive } }
        val holder = HolderNames.next(context.entropy)
        while (true) {
            val _ = attempted {
                val leaderships = coordination.campaign(lease = model.lease, holder = holder, ttl = model.ttl)
                leaderships.collectLatest { leadership ->
                    val fence = (leadership as? Leadership.Leading)?.fence
                    if (fence != null) lead(context, session, Term(coordination, model, fence))
                }
            }
            signals.campaignFailed(JobsEvent.CampaignFailed(model.lease))
            delay(model.ttl)
        }
    }

    private suspend fun lead(context: AddonContext, session: JobSession, term: Term) {
        val lane = Lane(
            name = Lane.EXCLUSIVE,
            context = context,
            settings = model,
            runs = JobRuns(context = context, signals = signals, term = term),
            records = JobRecords(term, signals),
        )
        try {
            session.lead(lane)
            signals.send(JobsEvent.LeadershipChanged(isLeading = true))
            while (true) {
                delay(RETRY)
                session.retry()
            }
        } finally {
            withContext(NonCancellable) { end(session, lane) }
        }
    }

    private suspend fun end(session: JobSession, lane: Lane) {
        val isEnded = lane.close(grace)
        session.follow()
        signals.statesLeft()
        if (!isEnded) signals.send(JobsEvent.Interrupted(grace))
        signals.send(JobsEvent.LeadershipChanged(isLeading = false))
    }

    private companion object {
        private const val GRACE_PARTS: Int = 4
        private const val ALONE: String =
            "Exclusive jobs need the agent of the mesh, the coordination of Postgres or the exclusivity Files"
        private val RETRY: Duration = 5.seconds
    }
}
