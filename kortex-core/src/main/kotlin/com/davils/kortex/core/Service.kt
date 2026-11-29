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

package com.davils.kortex.core

import com.davils.knot.shutdown.Shutdown
import com.davils.knot.shutdown.ShutdownReason
import com.davils.knot.shutdown.ShutdownRegistration
import com.davils.knot.shutdown.eventBus
import com.davils.knot.shutdown.report.ShutdownReport
import com.davils.knot.shutdown.shutdown
import com.davils.kollect.core.MeterRegistry
import com.davils.kollect.core.meterRegistry
import com.davils.konfetti.core.EventBus
import com.davils.konfetti.core.eventBus
import com.davils.konfetti.core.publish.Emitter
import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.core.internal.plugin.Assembled
import com.davils.kortex.core.internal.plugin.Instances
import com.davils.kortex.core.internal.plugin.PluginPipeline
import com.davils.kortex.core.internal.plugin.StartedPlugin
import com.davils.kortex.core.plugin.Plugin
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * A service: its plugins, started in the order of their dependencies, and its coordinated shutdown, which runs their
 * tasks phase by phase and cancels their scopes last, in reverse order. Made with [service].
 *
 * A service starts once and stops once. [start] starts every plugin; when one fails, every plugin that already
 * started is stopped again and the service is [ServiceState.Failed]. [stop] runs the coordinated shutdown of Knot with
 * the tasks of every plugin; a shutdown the application handed in and initiates itself stops the service just as
 * well. The service starts no thread and installs no process hook.
 *
 * Thread-safe.
 *
 * @since 1.0.0
 */
public class Service internal constructor(
    configuration: ServiceConfiguration,
    scope: CoroutineScope,
    private val dispatcher: CoroutineDispatcher,
) {
    private val serviceScope: CoroutineScope =
        CoroutineScope(scope.coroutineContext + SupervisorJob(scope.coroutineContext[Job]))
    private val telemetry: Telemetry = configuration.telemetry
    private val order: List<Assembled<*, *>> = configuration.order
    private val instances: Instances = Instances()
    private val started: MutableList<StartedPlugin> = mutableListOf()
    private val lock: Mutex = Mutex()
    private val stateFlow: MutableStateFlow<ServiceState> = MutableStateFlow(ServiceState.Created)

    /**
     * The identity of the service.
     *
     * @since 1.0.0
     */
    public val identity: ServiceIdentity = configuration.serviceIdentity

    /**
     * The event bus of the service: the one of the application, or the service's own.
     *
     * @since 1.0.0
     */
    public val events: EventBus = telemetry.events ?: eventBus(serviceScope)

    /**
     * The meters of the service: the registry of the application, or the service's own.
     *
     * @since 1.0.0
     */
    public val meters: MeterRegistry =
        telemetry.meters ?: meterRegistry(clock = telemetry.clock, timeSource = telemetry.timeSource)

    /**
     * The coordinated shutdown of the service: the one of the application, or the service's own.
     *
     * @since 1.0.0
     */
    public val shutdown: Shutdown = configuration.shutdown ?: shutdown(serviceScope) {
        name = identity.name
        events = this@Service.events
        meters = this@Service.meters
        tracer = telemetry.tracer
        clock = telemetry.clock
        timeSource = telemetry.timeSource
    }

    private val emitter: Emitter<ServiceEvent> = Emitter(events, ServiceEvent.TOPIC)

    /**
     * Where the service is in its life.
     *
     * @since 1.0.0
     */
    public val state: StateFlow<ServiceState> = stateFlow.asStateFlow()

    /**
     * The names of the plugins, in the order they start.
     *
     * @since 1.0.0
     */
    public val plugins: List<String> = configuration.pluginNames

    init {
        val isOwningEvents = telemetry.events == null
        val registration = shutdown.register {
            announce { task(ANNOUNCE_TASK) { action { announce() } } }
            flush { task(FLUSH_TASK) { action { finish() } } }
            if (isOwningEvents) eventBus(bus = events, name = EVENTS_TASK)
        }
        registration.getOrThrow()
    }

    /**
     * Starts every plugin, each after the plugins it needs, on the dispatcher of the service.
     *
     * @return success once every plugin started, or why the service did not start.
     * @since 1.0.0
     */
    public suspend fun start(): Outcome<Unit, StartFailure> = lock.withLock {
        val refusal = refusalOf()
        if (refusal != null) return@withLock Outcome.Failure(refusal)
        launch()
    }

    /**
     * Stops the service through its coordinated shutdown, or waits for the shutdown that already runs.
     *
     * @param reason why the service stops.
     * @return the report of the shutdown.
     * @since 1.0.0
     */
    public suspend fun stop(reason: ShutdownReason = ShutdownReason.Requested()): ShutdownReport =
        shutdown.initiate(reason)

    /**
     * Returns the instance of [plugin].
     *
     * @param I the instance of the plugin.
     * @param plugin the plugin.
     * @return the instance, or null when the plugin is not installed or has not started.
     * @since 1.0.0
     */
    public fun <I : Any> plugin(plugin: Plugin<*, *, I>): I? = instances.find(plugin)

    override fun toString(): String = "Service($identity, ${stateFlow.value})"

    private fun refusalOf(): StartFailure? {
        if (shutdown.isStarted) return StartFailure.ShuttingDown
        val isFirst = stateFlow.compareAndSet(expect = ServiceState.Created, update = ServiceState.Starting)
        return StartFailure.AlreadyStarted.takeUnless { isFirst }
    }

    private suspend fun launch(): Outcome<Unit, StartFailure> {
        val failure = order.firstNotNullOfOrNull { assembled -> startOf(assembled) } ?: afterStart()
        if (failure != null) {
            withdraw()
            stateFlow.value = ServiceState.Failed
            emitter.emit { ServiceEvent.StartFailed(identity, failure) }
            return Outcome.Failure(failure)
        }
        stateFlow.value = ServiceState.Running
        emitter.emit { ServiceEvent.Started(identity, plugins) }
        return Outcome.Success(Unit)
    }

    private suspend fun startOf(assembled: Assembled<*, *>): StartFailure? {
        assembled.bind(instances)
        val pluginJob = SupervisorJob(serviceScope.coroutineContext[Job])
        val pluginScope = CoroutineScope(serviceScope.coroutineContext + pluginJob + CoroutineName(assembled.name))
        val pipeline = pipelineOf(pluginScope)
        val outcome = withContext(dispatcher) { assembled.start(pipeline, instances) }
        val cause = outcome.exceptionOrNull()
        if (cause != null) {
            pluginJob.cancel()
            return StartFailure.PluginFailed(plugin = assembled.name, cause = cause)
        }
        val registration = assembled.register(shutdown, instances)
        started += StartedPlugin(
            assembled = assembled,
            pipeline = pipeline,
            scope = pluginScope,
            registration = registration,
        )
        val refused = registration as? ShutdownRegistration.Refused
        return refused?.let { StartFailure.ShutdownRefused(assembled.name) }
    }

    private suspend fun afterStart(): StartFailure? = started.toList().firstNotNullOfOrNull { plugin ->
        val outcome = withContext(dispatcher) { plugin.assembled.started(plugin.pipeline) }
        val cause = outcome.exceptionOrNull()
        cause?.let { found -> StartFailure.PluginFailed(plugin = plugin.assembled.name, cause = found) }
    }

    private fun pipelineOf(pluginScope: CoroutineScope): PluginPipeline = PluginPipeline(
        identity = identity,
        scope = pluginScope,
        dispatcher = dispatcher,
        events = events,
        meters = meters,
        tracer = telemetry.tracer,
        clock = telemetry.clock,
        timeSource = telemetry.timeSource,
        entropy = telemetry.entropy,
        shutdown = shutdown,
    )

    private fun withdraw() {
        started.asReversed().forEach(StartedPlugin::withdraw)
        started.clear()
        instances.clear()
    }

    private fun announce() {
        stateFlow.compareAndSet(expect = ServiceState.Running, update = ServiceState.Stopping)
        emitter.emit { ServiceEvent.Stopping(identity) }
    }

    private suspend fun finish() {
        lock.withLock {
            started.asReversed().forEach(StartedPlugin::cancel)
            started.clear()
            stateFlow.value = ServiceState.Stopped
        }
    }

    private companion object {
        private const val ANNOUNCE_TASK: String = "kortex.service.announce"
        private const val FLUSH_TASK: String = "kortex.service.finish"
        private const val EVENTS_TASK: String = "kortex.events"
    }
}
