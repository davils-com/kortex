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
import com.davils.knot.failure.FailureOrigin
import com.davils.knot.shutdown.ShutdownReason
import com.davils.knot.testing.RecordingFailureSink
import com.davils.kortex.core.fixture.described
import com.davils.kortex.core.kontext.fixture.withScope
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf

class ServiceFailureTest : FunSpec({
    context("the failure handler of a service") {
        test("writes a report and keeps the service running for a failure that is not fatal") {
            withScope { scope ->
                val sink = RecordingFailureSink()
                val service = described(scope) { failure { sinks { sink("crashes", sink) } } }
                val _ = service.start()
                val _ = service.failures.report(IllegalStateException("broken"), FailureOrigin.Job("import"))
                sink.reports.size shouldBe 1
                service.host.state.value shouldBe HostState.Running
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
                service.failures.submit(IllegalStateException("broken"), FailureOrigin.Job("import"))
                val report = service.shutdown.awaitTermination()
                report.reason.shouldBeInstanceOf<ShutdownReason.FatalError>()
                sink.reports.size shouldBe 1
                service.host.state.value shouldBe HostState.Stopped
            }
        }
    }
})
