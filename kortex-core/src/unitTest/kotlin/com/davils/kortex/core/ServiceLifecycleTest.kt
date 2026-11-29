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

import com.davils.knot.shutdown.shutdown
import com.davils.kollect.core.trace.Tracer
import com.davils.konfetti.core.EventBus
import com.davils.konfetti.testing.EventRecorder
import com.davils.konfetti.testing.testEventBus
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kortex.core.fixture.SERVICE_NAME
import com.davils.kortex.core.fixture.Watched
import com.davils.kortex.core.fixture.testDispatcher
import com.davils.kortex.core.fixture.testService
import com.davils.kortex.core.fixture.withScope
import com.davils.kortex.core.plugin.ContributionKey
import com.davils.kortex.core.plugin.createPlugin
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.matchers.types.shouldBeSameInstanceAs
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val BASE: String = "base"
private const val TASK: String = "shared.task"
private const val WATCHED: String = "watched"

private val words: ContributionKey<String> = ContributionKey("words")

private val Base = createPlugin<String>(name = BASE) {
    contribute(words, "first")
    start { BASE }
}

private val Optional = createPlugin<String>(name = "optional") {
    val base = optional(Base)
    start { base.get() ?: "absent" }
}

private val Collector = createPlugin<List<String>>(name = "collector") {
    contribute(words, "second")
    val contributed = collect(words)
    start { contributed.all() }
}

private val Late = createPlugin<String>(name = "late") {
    val setup = this
    start {
        setup.contribute(words, "too late")
        "late"
    }
}

private val Failing = createPlugin<String>(name = "failing") {
    requires(Base)
    start { error("cannot start") }
}

private fun sharing(name: String) = createPlugin<String>(name = name) {
    shutdown { release { task(TASK) { action { } } } }
    start { name }
}

private fun watching(stopped: MutableStateFlow<List<String>>) = createPlugin<Watched>(name = WATCHED) {
    shutdown { watched ->
        val name = watched.pipeline.identity.name
        release { task("$WATCHED.release") { action { stopped.update { names -> names + name } } } }
    }
    start {
        val job = scope.launch { awaitCancellation() }
        Watched(job, this)
    }
}

private fun recorderOf(scope: CoroutineScope, bus: EventBus): EventRecorder<ServiceEvent> {
    val recorder = EventRecorder<ServiceEvent>()
    val topic = bus.declare(ServiceEvent.TOPIC).getOrThrow()
    topic.consume(name = "test", owner = scope) { handle(recorder::record) }
    return recorder
}

class ServiceLifecycleTest : FunSpec({
    context("a start") {
        test("starts every plugin and hands every one its dependencies and contributions") {
            withScope { scope ->
                val described = testService(scope) {
                    install(Collector)
                    install(Optional)
                    install(Base)
                }
                described.start() shouldBe Outcome.Success(Unit)
                described.state.value shouldBe ServiceState.Running
                described.plugin(Optional) shouldBe BASE
                described.plugin(Collector) shouldBe listOf("second", "first")
                described.stop()
            }
        }

        test("hands an optional plugin that is not installed as null") {
            withScope { scope ->
                val described = testService(scope) { install(Optional) }
                described.start()
                described.plugin(Optional) shouldBe "absent"
                described.plugin(Base) shouldBe null
                described.stop()
            }
        }

        test("starts only once") {
            withScope { scope ->
                val described = testService(scope) { install(Base) }
                described.start()
                described.start() shouldBe Outcome.Failure(StartFailure.AlreadyStarted)
                described.stop()
            }
        }

        test("hands every plugin the pipeline of the service") {
            withScope { scope ->
                val bus = testEventBus(scope)
                val external = shutdown(scope)
                val stopped = MutableStateFlow(emptyList<String>())
                val watcher = watching(stopped)
                val described = testService(scope) {
                    telemetry { events = bus }
                    shutdown = external
                    install(watcher)
                }
                described.start()
                val pipeline = checkNotNull(described.plugin(watcher)).pipeline
                pipeline.identity shouldBe described.identity
                pipeline.events shouldBeSameInstanceAs bus
                pipeline.meters shouldBeSameInstanceAs described.meters
                pipeline.shutdown shouldBeSameInstanceAs external
                pipeline.tracer shouldBe Tracer.None
                pipeline.dispatcher shouldBe testDispatcher()
                pipeline.toString() shouldBe "Pipeline(orders)"
                described.stop()
            }
        }
    }

    context("a failed start") {
        test("stops every plugin that started and reports the plugin that failed") {
            withScope { scope ->
                val bus = testEventBus(scope)
                val recorder = recorderOf(scope, bus)
                val stopped = MutableStateFlow(emptyList<String>())
                val watcher = watching(stopped)
                val described = testService(scope) {
                    telemetry { events = bus }
                    install(watcher)
                    install(Base)
                    install(Failing)
                }
                val outcome = described.start()
                val failure = outcome.failureOrNull().shouldBeInstanceOf<StartFailure.PluginFailed>()
                failure.plugin shouldBe "failing"
                failure.toString() shouldBe "PluginFailed(plugin=failing, cause=IllegalStateException)"
                described.state.value shouldBe ServiceState.Failed
                described.plugin(Base) shouldBe null
                recorder.awaitCount(1).single().payload shouldBe ServiceEvent.StartFailed(described.identity, failure)
                described.stop()
                stopped.value shouldBe emptyList()
            }
        }

        test("refuses a plugin whose shutdown task another plugin already registered") {
            withScope { scope ->
                val described = testService(scope) {
                    install(sharing("one"))
                    install(sharing("two"))
                }
                described.start() shouldBe Outcome.Failure(StartFailure.ShutdownRefused("two"))
                described.stop()
            }
        }

        test("fails a plugin that contributes after its setup") {
            withScope { scope ->
                val described = testService(scope) { install(Late) }
                val outcome = described.start()
                val failure = outcome.failureOrNull().shouldBeInstanceOf<StartFailure.PluginFailed>()
                failure.cause.shouldBeInstanceOf<IllegalStateException>()
                described.stop()
            }
        }
    }

    context("a stop") {
        test("runs the shutdown tasks of the plugins, cancels their scopes and refuses another start") {
            withScope { scope ->
                val bus = testEventBus(scope)
                val recorder = recorderOf(scope, bus)
                val stopped = MutableStateFlow(emptyList<String>())
                val watcher = watching(stopped)
                val described = testService(scope) {
                    telemetry { events = bus }
                    install(watcher)
                }
                described.start()
                val watched = checkNotNull(described.plugin(watcher))
                described.stop()
                stopped.value shouldBe listOf(SERVICE_NAME)
                watched.job.isCancelled shouldBe true
                described.state.value shouldBe ServiceState.Stopped
                described.start() shouldBe Outcome.Failure(StartFailure.ShuttingDown)
                recorder.awaitCount(2).map { envelope -> envelope.payload } shouldBe listOf(
                    ServiceEvent.Started(described.identity, listOf(WATCHED)),
                    ServiceEvent.Stopping(described.identity),
                )
            }
        }

        test("follows a shutdown the application initiates") {
            withScope { scope ->
                val external = shutdown(scope)
                val described = testService(scope) {
                    shutdown = external
                    install(Base)
                }
                described.start()
                val done = CompletableDeferred<Unit>()
                scope.launch {
                    external.initiate()
                    done.complete(Unit)
                }
                done.await()
                described.state.value shouldBe ServiceState.Stopped
            }
        }

        test("stops a service that never started") {
            withScope { scope ->
                val described = testService(scope) { install(Base) }
                described.stop()
                described.state.value shouldBe ServiceState.Stopped
                described.toString() shouldBe "Service(${described.identity}, Stopped)"
            }
        }
    }
})
