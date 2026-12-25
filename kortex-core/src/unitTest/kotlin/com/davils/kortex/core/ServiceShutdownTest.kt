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

import com.davils.kaddon.core.addon.Addon
import com.davils.kaddon.core.addon.Unconfigured
import com.davils.kaddon.core.addon.UnconfiguredBuilder
import com.davils.kaddon.core.addon.createAddon
import com.davils.kheck.core.sink.custom.sink
import com.davils.kheck.testing.CapturingSink
import com.davils.knot.failure.FailureOrigin
import com.davils.knot.failure.sink.FailureSink
import com.davils.konfetti.core.publish.Emitter
import com.davils.kore.kheck.info
import com.davils.kortex.core.extension.ServiceFailureSinks
import com.davils.kortex.core.fixture.RecordingLogging
import com.davils.kortex.core.fixture.described
import com.davils.kortex.core.fixture.loggingAddon
import com.davils.kortex.core.kontext.fixture.withScope
import com.davils.kortex.core.logging.EventLog
import com.davils.kortex.core.logging.EventLogs
import com.davils.kortex.core.logging.Logging
import com.davils.kortex.core.logging.fixture.GREETED
import com.davils.kortex.core.logging.fixture.Greeted
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val MEMORY: String = "memory"
private const val BROKEN: String = "broken"

private val latency = 200.milliseconds

private val LateGreeter: Addon<UnconfiguredBuilder, Unconfigured, Emitter<Greeted>> =
    createAddon(id = "com.acme.late") {
        extend(EventLogs, EventLog(Greeted.TOPIC) { info { GREETED } })
        shutdown { emitter ->
            drain { task("late") { action { emitter.send(Greeted()) } } }
        }
        stop { emitter -> emitter.send(Greeted()) }
        start { Emitter(events, Greeted.TOPIC) }
    }

class ServiceShutdownTest : FunSpec({
    context("the shutdown of a service") {
        test("still logs the events of work that ends while it drains and of addons that stop") {
            withScope { scope ->
                val memory = CapturingSink()
                val service = described(scope) {
                    kaddon {
                        install(Logging) { kheck { sink(MEMORY, memory) } }
                        install(LateGreeter)
                    }
                }
                val _ = service.start()
                service.stop().isClean shouldBe true
                memory.messages.count { message -> message == GREETED } shouldBe 2
            }
        }

        test("leaves time for the other addons and closes the logging when the stop of one hangs") {
            withScope { scope ->
                val logging = RecordingLogging()
                val stopped = CompletableDeferred<Unit>()
                val service = described(scope) {
                    shutdown { gracePeriod = 15.seconds }
                    kaddon {
                        install(loggingAddon(logging))
                        install(
                            createAddon(id = "com.acme.first") {
                                start { }
                                stop { stopped.complete(Unit) }
                            },
                        )
                        install(
                            createAddon(id = "com.acme.hanging") {
                                start { }
                                stop { awaitCancellation() }
                            },
                        )
                    }
                }
                val _ = service.start()
                val _ = service.stop()
                stopped.isCompleted shouldBe true
                logging.messagesAtClose.value shouldNotBe null
            }
        }

        test("closes the logging even when the whole grace period is used up") {
            withScope { scope ->
                val logging = RecordingLogging()
                val service = described(scope) {
                    shutdown {
                        gracePeriod = 1.seconds
                        stop { task("hanging") { action { awaitCancellation() } } }
                    }
                    kaddon { install(loggingAddon(logging)) }
                }
                val _ = service.start()
                service.stop().isClean shouldBe false
                logging.budgets.value.size shouldBe 1
            }
        }

        test("still writes the report of a failure of an addon that stops, also to a slow sink") {
            withScope { scope ->
                val reports = CopyOnWriteArrayList<String>()
                val slow = FailureSink { report ->
                    delay(latency)
                    reports += report.failure.id.toString()
                }
                val service = described(scope) {
                    kaddon {
                        install(
                            createAddon(id = "com.acme.sinks") {
                                extend(ServiceFailureSinks, slow)
                                start { }
                                stop { failures.submit(IllegalStateException(BROKEN), FailureOrigin.Job(BROKEN)) }
                            },
                        )
                    }
                }
                val _ = service.start()
                service.stop().isClean shouldBe true
                reports.size shouldBe 1
            }
        }
    }
})
