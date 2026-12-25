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

import com.davils.kaddon.core.HostState
import com.davils.kaddon.core.addon.Addon
import com.davils.kaddon.core.addon.Unconfigured
import com.davils.kaddon.core.addon.UnconfiguredBuilder
import com.davils.kaddon.core.addon.createAddon
import com.davils.knot.failure.FailureOrigin
import com.davils.knot.failure.sink.FailureSink
import com.davils.knot.shutdown.ShutdownReason
import com.davils.knot.testing.RecordingFailureSink
import com.davils.kortex.core.extension.ServiceFailureSinks
import com.davils.kortex.core.fixture.RecordingLogging
import com.davils.kortex.core.fixture.described
import com.davils.kortex.core.fixture.loggingAddon
import com.davils.kortex.core.kontext.fixture.withScope
import io.kotest.assertions.nondeterministic.eventually
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration.Companion.seconds

private const val BROKEN: String = "broken"
private const val IMPORT: String = "import"
private const val HANGING: String = "com.acme.hanging"
private const val MISSED: String = "The failure sink of an addon"

private fun sinkAddon(id: String, sink: FailureSink): Addon<UnconfiguredBuilder, Unconfigured, Unit> =
    createAddon(id = id) {
        extend(ServiceFailureSinks, sink)
        start { }
    }

class ServiceFailureTest : FunSpec({
    context("the failure handler of a service") {
        test("writes a report and keeps the service running for a failure that is not fatal") {
            withScope { scope ->
                val sink = RecordingFailureSink()
                val service = described(scope) { failure { sinks { sink("crashes", sink) } } }
                val _ = service.start()
                val _ = service.failures.report(IllegalStateException(BROKEN), FailureOrigin.Job(IMPORT))
                sink.reports.size shouldBe 1
                service.host.state.value shouldBe HostState.Running
                val _ = service.stop()
            }
        }

        test("reaches the sink of one addon while the sink of another hangs, and logs whose sink it was") {
            withScope { scope ->
                val logging = RecordingLogging()
                val written = CompletableDeferred<Unit>()
                val service = described(scope) {
                    kaddon {
                        install(loggingAddon(logging))
                        install(sinkAddon(id = HANGING) { awaitCancellation() })
                        install(sinkAddon(id = "com.acme.sound") { written.complete(Unit) })
                    }
                }
                val _ = service.start()
                service.failures.submit(IllegalStateException(BROKEN), FailureOrigin.Job(IMPORT))
                withTimeout(20.seconds) { written.await() }
                eventually(20.seconds) {
                    val told = logging.logger.records.filter { record -> record.message.startsWith(MISSED) }
                    told.map { record -> "${record.fields["addon"]}" } shouldBe listOf("\"$HANGING\"")
                }
                val _ = service.stop()
            }
        }

        test("names the class of what a sink of an addon throws") {
            withScope { scope ->
                val logging = RecordingLogging()
                val service = described(scope) {
                    kaddon {
                        install(loggingAddon(logging))
                        install(sinkAddon(id = "com.acme.failing") { error(BROKEN) })
                    }
                }
                val _ = service.start()
                val _ = service.failures.report(IllegalStateException(BROKEN), FailureOrigin.Job(IMPORT))
                val told = logging.logger.records.single { record -> record.message.startsWith(MISSED) }
                "${told.fields}" shouldContain "IllegalStateException"
                "${told.fields}" shouldNotContain BROKEN
                val _ = service.stop()
            }
        }

        test("writes the report of a fatal failure and then shuts the service down") {
            withScope { scope ->
                val sink = RecordingFailureSink()
                val service = described(scope) {
                    failure {
                        classify { fatal<IllegalStateException>() }
                        sinks { sink("crashes", sink) }
                    }
                }
                val _ = service.start()
                service.failures.submit(IllegalStateException(BROKEN), FailureOrigin.Job(IMPORT))
                val report = service.shutdown.awaitTermination()
                report.reason.shouldBeInstanceOf<ShutdownReason.FatalError>()
                sink.reports.size shouldBe 1
                service.host.state.value shouldBe HostState.Stopped
            }
        }
    }
})
