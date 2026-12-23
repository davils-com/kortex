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

import com.davils.kaddon.core.HostOutcome
import com.davils.kaddon.core.HostState
import com.davils.kaddon.core.StartFailure
import com.davils.kaddon.core.addon.AddonContext
import com.davils.kaddon.core.addon.createAddon
import com.davils.knot.shutdown.ShutdownReason
import com.davils.kollect.core.meterRegistry
import com.davils.konfetti.core.eventBus
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.getOrNull
import com.davils.kore.kheck.LogLevel
import com.davils.kortex.core.fixture.NAME
import com.davils.kortex.core.fixture.awaitChildrenOf
import com.davils.kortex.core.fixture.described
import com.davils.kortex.core.fixture.ownJob
import com.davils.kortex.core.kontext.fixture.withScope
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.matchers.types.shouldBeSameInstanceAs
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.seconds

private const val HANDOFF: String = "instance.handoff"

class ServiceTest : FunSpec({
    context("a service") {
        test("starts its addons with its own shutdown, failure handler and identity, and stops them") {
            withScope { scope ->
                val seen = CompletableDeferred<AddonContext>()
                val probe = createAddon<AddonContext>(id = "com.acme.probe") {
                    start {
                        seen.complete(this)
                        this
                    }
                }
                val service = described(scope) { kaddon { install(probe) } }
                service.start().failureOrNull() shouldBe null
                service.host.state.value shouldBe HostState.Running
                val context = seen.await()
                context.shutdown shouldBeSameInstanceAs service.shutdown
                context.failures shouldBeSameInstanceAs service.failures
                context.host.name shouldBe NAME
                service.stop().isClean shouldBe true
                service.host.state.value shouldBe HostState.Stopped
                service.failures.isClosed shouldBe true
            }
        }

        test("runs until something shuts it down and returns the report") {
            withScope { scope ->
                val service = described(scope)
                val stopping = scope.launch {
                    service.host.state.collect { state ->
                        if (state == HostState.Running) {
                            val _ = service.shutdown.initiate(ShutdownReason.Requested(source = "test"))
                        }
                    }
                }
                val report = checkNotNull(service.run().getOrNull())
                report.reason shouldBe ShutdownReason.Requested(source = "test")
                stopping.cancel()
            }
        }

        test("shuts down at once and returns why when its start fails") {
            withScope { scope ->
                val broken = createAddon<Unit>(id = "com.acme.broken") { start { error("broken") } }
                val service = described(scope) { kaddon { install(broken) } }
                val failure = service.run().failureOrNull()
                failure.shouldBeInstanceOf<StartFailure.AddonFailed>()
                service.shutdown.isStarted shouldBe true
            }
        }

        test("tells a concluded start apart and shuts down without a failure") {
            withScope { scope ->
                val concluding = createAddon<Unit>(id = "com.acme.handoff") { start { conclude(HANDOFF) } }
                val service = described(scope) { kaddon { install(concluding) } }

                val started = service.start()
                val concluded = started.getOrNull().shouldBeInstanceOf<HostOutcome.Concluded>()
                concluded.reason shouldBe HANDOFF
                service.host.state.value shouldBe HostState.Stopped
                service.stop().isClean shouldBe true
            }
        }

        test("runs a concluded start to its end") {
            withScope { scope ->
                val concluding = createAddon<Unit>(id = "com.acme.handoff") { start { conclude(HANDOFF) } }
                val service = described(scope) { kaddon { install(concluding) } }

                service.run().getOrNull()?.isClean shouldBe true
                service.shutdown.isStarted shouldBe true
            }
        }

        test("names its shutdown after itself and keeps the budgets and tasks the block declares") {
            withScope { scope ->
                val released = CompletableDeferred<Unit>()
                val service = described(scope) {
                    shutdown {
                        gracePeriod = 12.seconds
                        release { task("files") { action { released.complete(Unit) } } }
                    }
                }
                service.shutdown.configuration.name shouldBe NAME
                service.shutdown.configuration.gracePeriod shouldBe 12.seconds
                val report = service.stop()
                released.isCompleted shouldBe true
                val tasks = report.tasks.map { task -> task.name.value }
                tasks shouldContainAll listOf("files", "kortex.$NAME.events-close", "kortex.$NAME.failures-close")
            }
        }

        test("shares the telemetry it is handed and leaves a bus it does not own open") {
            withScope { scope ->
                val bus = eventBus(scope)
                val registry = meterRegistry()
                val service = described(scope) {
                    telemetry {
                        events = bus
                        meters = registry
                    }
                }
                service.host.events shouldBeSameInstanceAs bus
                service.host.meters shouldBeSameInstanceAs registry
                service.shutdown.configuration.events shouldBeSameInstanceAs bus
                service.failures.configuration.meters shouldBeSameInstanceAs registry
                val report = service.stop()
                report.tasks.none { task -> task.name.value.contains("events") } shouldBe true
            }
        }

        test("ends its own coroutines after the shutdown and leaves the scope it was given alone") {
            withScope { scope ->
                val service = described(scope)
                service.start().failureOrNull() shouldBe null
                val own = service.host.scope.ownJob
                val _ = service.stop()
                own.join()
                awaitChildrenOf(scope)
                scope.isActive shouldBe true
            }
        }

        test("writes no log unless an addon brings a logging") {
            withScope { scope ->
                val service = described(scope)
                service.logger.isEnabled(LogLevel.Error) shouldBe false
                val _ = service.stop()
            }
        }

        test("shows its identity and state only") {
            withScope { scope ->
                val service = described(scope)
                service.toString() shouldStartWith "Service($NAME@"
                val _ = service.stop()
            }
        }
    }
})
