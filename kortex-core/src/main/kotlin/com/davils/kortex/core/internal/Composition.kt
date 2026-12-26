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

package com.davils.kortex.core.internal

import com.davils.kaddon.core.Host
import com.davils.kaddon.core.HostBuilder
import com.davils.kaddon.core.TelemetryBuilder
import com.davils.kaddon.core.TimeoutsBuilder
import com.davils.kaddon.core.extension.Extensions
import com.davils.kaddon.core.health.HealthStatus
import com.davils.knot.failure.FailureHandler
import com.davils.knot.shutdown.Shutdown
import com.davils.knot.shutdown.ShutdownBuilder
import com.davils.knot.shutdown.shutdown
import com.davils.kollect.core.meterRegistry
import com.davils.konfetti.core.EventBus
import com.davils.konfetti.core.eventBus
import com.davils.kore.core.identity.UuidV7
import com.davils.kore.core.identity.generator.UuidGenerator
import com.davils.kore.core.validation.violation.ViolationPath
import com.davils.kortex.core.Service
import com.davils.kortex.core.logging.LoggingContext
import com.davils.kortex.core.process.ProcessContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import com.davils.kaddon.core.kaddon as hostOf

private const val EVENTS_LOGGER: String = "events"

internal class Composition(
    private val plan: Plan,
    private val parent: CoroutineScope,
    private val dispatcher: CoroutineDispatcher,
) {
    private val scope: CoroutineScope =
        CoroutineScope(parent.coroutineContext + SupervisorJob(parent.coroutineContext[Job]))
    private var name: String = ShutdownBuilder.DEFAULT_NAME
    private val relay: LogRelay = LogRelay()
    private val log: ServiceLog = ServiceLog(relay.logger)
    private var host: Host? = null
    private val points: ServicePoints =
        ServicePoints(isStopping = { host?.run { shutdown.isStarted } == true }, health = { healthOf() })
    private val sinks: SinkRelay = SinkRelay(log)
    private var logging: LoggingSlot? = null
    private var process: ProcessSlot? = null
    private var handler: FailureHandler? = null
    private var isFinished: Boolean = false
    private val released: CompletableDeferred<Unit> = CompletableDeferred()

    val refusals: Refusals = Refusals()

    fun compose(instances: UuidGenerator<UuidV7>) {
        var wiring: Wiring? = null
        host = refusals.contained(ViolationPath.ROOT) {
            hostOf(scope = scope, dispatcher = dispatcher, instances = instances) {
                declareIdentity()
                val wired = wired()
                wiring = wired
                install(points.addon)
                describe(wired)
            }
        }
        val isMisplaced = host != null && plan.identity == null
        if (isMisplaced) refusals.add(path = ViolationPath.named(Plan.IDENTITY), problem = Problem.MISPLACED_IDENTITY)
        wiring?.takeIf { refusals.isEmpty }?.let(::extended)
    }

    fun finish(): Service {
        val composed = host.finished()
        val bound = process.finished()
        val writing = logging.finished()
        isFinished = true
        val _ = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            release(bound = bound, writing = writing, after = composed.shutdown)
        }
        follow(shutdown = composed.shutdown, writing = writing, bound = bound)
        log.assembled(host = composed, isBound = bound.process != null)
        return Service(
            host = composed,
            logger = relay.logger,
            slot = bound,
            released = released,
            sinks = sinks,
        )
    }

    fun settle() {
        if (isFinished) return
        process?.release()
        handler?.close()
        val _ = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            logging?.close()
            scope.cancel()
        }
    }

    private fun extended(wiring: Wiring) {
        val signals = wiring.signals
        val context = LoggingContext(
            scope = scope,
            dispatcher = dispatcher,
            meters = signals.meters,
            clock = signals.clock,
            timeSource = signals.timeSource,
        )
        val writing = LoggingSlot(relay = relay, log = log, context = context)
        val tied = ProcessSlot(log = log, context = ProcessContext(wiring.shutdown), failures = wiring.failures)
        logging = writing
        process = tied
        sinks.use(points.sinks.values.value)
        val isLogged = contribute(points.loggings, writing::open)
        if (!isLogged) relay.detach()
        val _ = contribute(points.processes, tied::bind)
        if (refusals.isEmpty) ShutdownTasks(name = name, wiring = wiring, refusals = refusals).register(writing)
    }

    private suspend fun healthOf(): HealthStatus = host.finished().health().status

    private fun <T : Any> T?.finished(): T = checkNotNull(this) { "Only a valid description is finished" }

    private fun <T : Any> contribute(extensions: Extensions<T>, use: (T) -> Unit): Boolean {
        val extension = extensions.values.value.firstOrNull() ?: return false
        val path = ViolationPath.named(ADDONS).key(extension.addon.value)
        return refusals.contained(path) { use(extension.value) } != null
    }

    private fun follow(shutdown: Shutdown, writing: LoggingSlot, bound: ProcessSlot) {
        val _ = scope.launch {
            points.loggings.values.collect { found ->
                if (!shutdown.isStarted) writing.follow(found.firstOrNull()?.value)
            }
        }
        val _ = scope.launch {
            points.sinks.values.collect { found ->
                if (!shutdown.isStarted) sinks.use(found)
            }
        }
        val _ = scope.launch {
            points.processes.values.collect { found ->
                if (!shutdown.isStarted) bound.follow(found.firstOrNull()?.value)
            }
        }
    }

    private suspend fun release(bound: ProcessSlot, writing: LoggingSlot, after: Shutdown) {
        try {
            val report = after.awaitTermination()
            writing.close(budget = LAST_CLOSE)
            bound.ended(report)
        } finally {
            bound.release()
            val _ = released.complete(Unit)
            scope.cancel()
        }
    }

    private fun HostBuilder.declareIdentity() {
        val declare = plan.identity ?: return
        identity {
            declare()
            this@Composition.name = name
        }
    }

    private fun HostBuilder.wired(): Wiring {
        var wiring: Wiring? = null
        telemetry { wiring = wire() }
        return checkNotNull(wiring) { "The telemetry block runs at once" }
    }

    private fun HostBuilder.describe(wiring: Wiring) {
        val root = wiring.signals.logger
        shutdown = wiring.shutdown
        logger = root
        val fair = wiring.shutdown.configuration.gracePeriod * STOP_SHARE
        timeouts { stop = minOf(a = fair, b = TimeoutsBuilder.DEFAULT_STOP) }
        plan.kaddon.invoke(this)
        refusals.reserve(
            block = Plan.KADDON,
            kept = mapOf("shutdown" to (shutdown === wiring.shutdown), "logger" to (logger === root)),
        )
    }

    private fun TelemetryBuilder.wire(): Wiring {
        plan.telemetry.invoke(this)
        refusals.reserve(block = Plan.TELEMETRY, kept = mapOf("failures" to (failures == null)))
        val signals = signals()
        val stopping = shutdownOf(signals)
        val reporting = Reporting(
            plan = plan,
            signals = signals,
            stopping = stopping,
            scope = scope,
            refusals = refusals,
            relay = sinks,
        )
        handler = reporting.failures
        events = signals.events
        meters = signals.meters
        failures = reporting.failures
        return Wiring(signals = signals, shutdown = stopping, failures = reporting.failures)
    }

    private fun TelemetryBuilder.signals(): Signals = Signals(
        telemetry = this,
        meters = meters ?: meterRegistry(clock = clock, timeSource = timeSource),
        events = events ?: ownEvents(),
        logger = relay.logger,
        failureDetail = plan.failureDetail,
    )

    private fun TelemetryBuilder.ownEvents(): EventBus {
        val source = timeSource
        val branch = relay.logger.child(EVENTS_LOGGER)
        return eventBus(scope) {
            timeSource = source
            logging { logger = branch }
        }
    }

    private fun shutdownOf(signals: Signals): Shutdown {
        val path = ViolationPath.named(Plan.SHUTDOWN)
        val ownName = ViolationPath.named("name")
        val declared = refusals.contained(path = path, isShown = { violation -> violation.path != ownName }) {
            shutdown(parent) { declare(signals) }
        }
        return declared ?: shutdown(parent)
    }

    private fun ShutdownBuilder.declare(signals: Signals) {
        val declaredName = this@Composition.name
        name = declaredName
        events = signals.events
        meters = signals.meters
        tracer = signals.tracer
        clock = signals.clock
        timeSource = signals.timeSource
        logging {
            logger = signals.logger
            failures = signals.failureDetail
        }
        plan.shutdown.invoke(this)
        refusals.reserve(
            block = Plan.SHUTDOWN,
            kept = mapOf(
                "name" to (name == declaredName),
                "events" to (events === signals.events),
                "meters" to (meters === signals.meters),
                "tracer" to (tracer === signals.tracer),
                "clock" to (clock === signals.clock),
                "timeSource" to (timeSource === signals.timeSource),
            ),
        )
    }

    private companion object {
        const val ADDONS: String = "addons"
        const val STOP_SHARE: Double = 0.4
        val LAST_CLOSE: Duration = 2.seconds
    }
}
