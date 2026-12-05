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

import com.davils.kollect.core.health.HealthIndicator
import com.davils.kortex.core.coordination.Coordination
import com.davils.kortex.core.coordination.Coordinations
import com.davils.kortex.core.health.HealthIndicators
import com.davils.kortex.core.health.IndicatorContribution
import com.davils.kortex.core.plugin.Pipeline
import com.davils.kortex.core.plugin.Plugin
import com.davils.kortex.core.plugin.createPlugin
import com.davils.kortex.core.tuning.TuningSources
import com.davils.kortex.core.tuning.tunable
import com.davils.kortex.plugin.kron.internal.Announcer
import com.davils.kortex.plugin.kron.internal.CoordinatedJobStore
import com.davils.kortex.plugin.kron.internal.Gate
import com.davils.kortex.plugin.kron.internal.Lead
import com.davils.kortex.plugin.kron.internal.Prepared
import com.davils.kron.core.JobContext
import com.davils.kron.core.JobStore
import com.davils.kron.core.ScheduleResult
import com.davils.kron.core.Scheduler
import com.davils.kron.core.scheduler
import com.davils.kron.knot.scheduler
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

private const val NAME: String = "scheduling"
private const val LEASE_PREFIX: String = "kron."
private const val LEASE_SUFFIX: String = ".jobs"

/**
 * The scheduler of a service on kron: built in the scope and on the dispatcher of the service with the clock, the
 * time source, the randomness and the telemetry of its pipeline, scheduling the jobs of its configuration and those
 * other plugins contribute under [ScheduledJobs] when the service starts, checked by the readiness of the service and
 * drained and closed by its shutdown.
 *
 * In a mesh the agent gives the service a coordination through the control plane, and the control plane gives one to
 * its own service on etcd. With it, a scheduler campaigns for a lease of its name: its coordinated jobs are paused on
 * every instance but the one that leads, and every fire claims its job and the time it was due under the fence of the
 * lead before it runs, so that a fire runs at most once in the whole service, also while the lead changes hands. A
 * fire whose claim fails or whose outcome is unknown is skipped and reported as [SchedulingEvent.Skipped]. The records
 * of the coordinated jobs are kept in the coordination, so that a new leader sees when a job last fired.
 *
 * The instance is the [Scheduler] of kron; jobs it schedules later run on every instance.
 *
 * @since 1.0.0
 */
public val Scheduling: Plugin<SchedulingBuilder, SchedulingConfiguration, Scheduler> =
    createPlugin(name = NAME, configuration = ::SchedulingBuilder) {
        val settings = configuration
        val contributed = collect(ScheduledJobs)
        val coordinations = collect(Coordinations)
        val sources = collect(TuningSources)
        val prepared = CompletableDeferred<Prepared>()
        val indicator = HealthIndicator { prepared.await().scheduler.check() }
        contribute(
            HealthIndicators,
            IndicatorContribution(name = settings.indicator, indicator = indicator, impact = settings.impact),
        )
        shutdown { instance -> scheduler(scheduler = instance, drainTimeout = settings.drainTimeout, name = NAME) }
        start {
            val definitions = settings.jobs + contributed.all()
            val coordination = coordinationOf(settings.coordination, coordinations.all())
            val tuned = tunable(
                definition = schedulingDefinition,
                baseline = SchedulingModel(),
                sources = sources.all(),
                scope = scope,
            )
            val made = prepare(
                pipeline = this,
                settings = settings,
                definitions = definitions,
                coordination = coordination,
                gate = Gate(tuned = tuned, announcer = Announcer(events)),
            )
            prepared.complete(made)
            made.scheduler
        }
        started {
            val made = prepared.await()
            made.lead?.let { lead -> coordinate(pipeline = this, settings = settings, prepared = made, lead = lead) }
        }
    }

private fun coordinationOf(mode: CoordinationMode, found: List<Coordination>): Coordination? {
    check(found.size <= 1) { "A service has at most one coordination" }
    val coordination = found.firstOrNull()
    check(mode != CoordinationMode.REQUIRED || coordination != null) {
        "The scheduler requires a coordination, but the service has none; install the agent or the control plane"
    }
    return coordination.takeIf { mode != CoordinationMode.LOCAL }
}

private suspend fun prepare(
    pipeline: Pipeline,
    settings: SchedulingConfiguration,
    definitions: List<JobDefinition>,
    coordination: Coordination?,
    gate: Gate,
): Prepared {
    val scope = CoroutineScope(pipeline.scope.coroutineContext + pipeline.dispatcher)
    val lease = LEASE_PREFIX + settings.name + LEASE_SUFFIX
    val coordinated = definitions.filter { definition -> coordination != null && definition.isCoordinated }
    val ids = coordinated.map { definition -> definition.id }.toSet()
    val lead = coordination?.let { found ->
        Lead(
            coordination = found,
            lease = lease,
            retention = settings.claimRetention,
            announcer = Announcer(pipeline.events),
        )
    }
    val store = lead?.let { held ->
        CoordinatedJobStore(coordination = coordination, lease = lease, fence = held.fence, coordinated = ids)
    }
    val running = scheduler(scope) {
        name = settings.name
        clock = pipeline.clock
        timeSource = pipeline.timeSource
        zone = settings.zone
        entropy = pipeline.entropy
        parallelism = settings.parallelism
        failureThreshold = settings.failureThreshold
        maxJobs = settings.maxJobs
        eventCapacity = settings.eventCapacity
        this.store = store ?: JobStore.None
        events = pipeline.events
        meters = pipeline.meters
        tracer = pipeline.tracer
    }
    val local = definitions.filter { definition -> definition.id !in ids }
    scheduled(running, local) { definition -> gate.gated(definition.id, definition.action) }
    return Prepared(scheduler = running, scope = scope, lead = lead, coordinated = coordinated, gate = gate)
}

private suspend fun coordinate(pipeline: Pipeline, settings: SchedulingConfiguration, prepared: Prepared, lead: Lead) {
    val running = prepared.scheduler
    val gate = prepared.gate
    scheduled(running, prepared.coordinated) { definition -> gate.gated(definition.id, lead.guarded(definition)) }
    val ids = prepared.coordinated.map { definition -> definition.id }.toSet()
    val jobs = running.jobs.value.filter { job -> job.id in ids }
    jobs.forEach { job -> job.pause() }
    val holder = pipeline.identity.instance.toString()
    prepared.scope.launch {
        lead.follow(holder = holder, ttl = settings.leadership, scheduler = running, coordinated = ids)
    }
}

private suspend fun scheduled(
    running: Scheduler,
    definitions: List<JobDefinition>,
    actionOf: (JobDefinition) -> suspend JobContext.() -> Unit,
) {
    val refusals = definitions.mapNotNull { definition ->
        val result = running.schedule(
            id = definition.id,
            trigger = definition.trigger,
            configure = definition.options,
            action = actionOf(definition),
        )
        "${definition.id.value}: $result".takeUnless { result is ScheduleResult.Scheduled }
    }
    if (refusals.isEmpty()) return
    running.close()
    error("The scheduler refused its jobs: $refusals")
}
