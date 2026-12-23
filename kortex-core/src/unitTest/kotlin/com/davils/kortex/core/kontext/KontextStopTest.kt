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

package com.davils.kortex.core.kontext

import com.davils.kaddon.core.UnloadFailure
import com.davils.kaddon.core.UnloadPolicy
import com.davils.kaddon.testing.RecordingTracer
import com.davils.kaddon.testing.testHost
import com.davils.kontext.core.container
import com.davils.kontext.core.container.ContainerState
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.core.kontext.fixture.Closes
import com.davils.kortex.core.kontext.fixture.Gateways
import com.davils.kortex.core.kontext.fixture.Ledger
import com.davils.kortex.core.kontext.fixture.broken
import com.davils.kortex.core.kontext.fixture.closing
import com.davils.kortex.core.kontext.fixture.withScope
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf

private const val CLOSE_SPAN: String = "kontext.close"

private fun RecordingTracer.closes(): Int = spans.count { span -> span.operation == CLOSE_SPAN }

class KontextStopTest : FunSpec({
    context("the stop of the host") {
        test("closes the container once") {
            withScope { scope ->
                val closes = Closes()
                val tracer = RecordingTracer()
                val host = testHost(scope) {
                    telemetry { this.tracer = tracer }
                    install(Gateways)
                    install(Kontext) {
                        modules(closing(closes))
                        bind(Gateways)
                    }
                }
                host.start().failureOrNull() shouldBe null
                val opened = checkNotNull(host.addons.find(Kontext))
                host.stop().isClean shouldBe true
                opened.state.value shouldBe ContainerState.Closed
                closes.count shouldBe 1
                tracer.closes() shouldBe 1
            }
        }
    }

    context("the unload of Kontext") {
        test("closes the container once, and the later stop of the host does not close it again") {
            withScope { scope ->
                val closes = Closes()
                val tracer = RecordingTracer()
                val host = testHost(scope) {
                    telemetry { this.tracer = tracer }
                    install(Kontext) { modules(closing(closes)) }
                }
                host.start().failureOrNull() shouldBe null
                val opened = checkNotNull(host.addons.find(Kontext))
                val report = checkNotNull(host.unload(Kontext.id).getOrNull())
                report.isClean shouldBe true
                opened.state.value shouldBe ContainerState.Closed
                closes.count shouldBe 1
                host.stop().isClean shouldBe true
                closes.count shouldBe 1
                tracer.closes() shouldBe 1
            }
        }

        test("reports an unclean unload when an instance of the container fails to close") {
            withScope { scope ->
                val host = testHost(scope) { install(Kontext) { modules(broken) } }
                host.start().failureOrNull() shouldBe null
                val report = checkNotNull(host.unload(Kontext.id).getOrNull())
                report.unclean shouldBe listOf(Kontext.id)
                val _ = host.stop()
            }
        }
    }

    context("the reload of Kontext") {
        test("closes the old container once and keeps the new one running until the host stops") {
            withScope { scope ->
                val closes = Closes()
                val tracer = RecordingTracer()
                val host = testHost(scope) {
                    telemetry { this.tracer = tracer }
                    install(Kontext) { modules(closing(closes)) }
                }
                host.start().failureOrNull() shouldBe null
                val old = checkNotNull(host.addons.find(Kontext))
                host.reload(Kontext) { modules(closing(closes)) }.failureOrNull() shouldBe null
                val reloaded = checkNotNull(host.addons.find(Kontext))
                old.state.value shouldBe ContainerState.Closed
                reloaded.state.value shouldBe ContainerState.Running
                closes.count shouldBe 1
                host.stop().isClean shouldBe true
                reloaded.state.value shouldBe ContainerState.Closed
                closes.count shouldBe 2
                tracer.closes() shouldBe 2
            }
        }
    }

    context("the unload of a bound addon") {
        test("is refused while Kontext needs it, and the container keeps running") {
            withScope { scope ->
                val host = testHost(scope) {
                    install(Gateways)
                    install(Kontext) { bind(Gateways) }
                }
                host.start().failureOrNull() shouldBe null
                val opened = checkNotNull(host.addons.find(Kontext))
                val refused = host.unload(Gateways.id)
                val failure = refused.failureOrNull().shouldBeInstanceOf<UnloadFailure.HasDependents>()
                failure.dependents shouldBe listOf(Kontext.id)
                opened.state.value shouldBe ContainerState.Running
                val _ = host.stop()
            }
        }

        test("unloads Kontext first in a cascade and closes its container") {
            withScope { scope ->
                val host = testHost(scope) {
                    install(Gateways)
                    install(Kontext) { bind(Gateways) }
                }
                host.start().failureOrNull() shouldBe null
                val opened = checkNotNull(host.addons.find(Kontext))
                val report = checkNotNull(host.unload(Gateways.id, UnloadPolicy.Cascade).getOrNull())
                report.addons shouldBe listOf(Kontext.id, Gateways.id)
                opened.state.value shouldBe ContainerState.Closed
                host.addons.find(Kontext) shouldBe null
                val _ = host.stop()
            }
        }
    }

    context("the close of a container") {
        test("fails with the number of instances that failed to close") {
            val opened = container(Profiles.LIVE) { modules(broken) }
            opened.await<Ledger>().name shouldBe "broken"
            val refusal = shouldThrow<IllegalStateException> { closed(opened) }
            refusal.message shouldBe "1 instances of the container failed to close"
        }
    }
})
