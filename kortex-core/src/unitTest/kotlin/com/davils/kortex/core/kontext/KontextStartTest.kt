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

import com.davils.kaddon.core.StartFailure
import com.davils.kaddon.core.StartPhase
import com.davils.kaddon.testing.RecordingLogger
import com.davils.kaddon.testing.RecordingTracer
import com.davils.kaddon.testing.testHost
import com.davils.kontext.core.Container
import com.davils.kontext.core.container.ContainerState
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kortex.core.kontext.fixture.GATEWAY
import com.davils.kortex.core.kontext.fixture.Gateway
import com.davils.kortex.core.kontext.fixture.Gateways
import com.davils.kortex.core.kontext.fixture.Payments
import com.davils.kortex.core.kontext.fixture.gateways
import com.davils.kortex.core.kontext.fixture.payments
import com.davils.kortex.core.kontext.fixture.withScope
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlin.time.Duration.Companion.milliseconds

private const val STARTED: String = "The container started"

class KontextStartTest : FunSpec({
    context("the start of the container") {
        test("offers the instances of the bound addons, which start first whatever order they were installed in") {
            withScope { scope ->
                val host = testHost(scope) {
                    install(Kontext) {
                        modules(payments)
                        bind(Gateways)
                    }
                    install(Gateways)
                }
                host.start().failureOrNull() shouldBe null
                val opened = checkNotNull(host.addons.find(Kontext))
                opened.await<Gateway>().host shouldBe GATEWAY
                opened.await<Payments>().charge(amount = 3) shouldBe "$GATEWAY:3"
                opened.state.value shouldBe ContainerState.Running
                val _ = host.stop()
            }
        }

        test("picks the variant of a module with the profile of the container") {
            withScope { scope ->
                val host = testHost(scope) {
                    install(Kontext) {
                        profile = Profiles.MOCK
                        modules(payments)
                    }
                }
                host.start().failureOrNull() shouldBe null
                val opened = checkNotNull(host.addons.find(Kontext))
                opened.profile shouldBe Profiles.MOCK
                opened.await<Payments>().charge(amount = 5) shouldBe "mock:5"
                val _ = host.stop()
            }
        }

        test("opens the container with the tracer, the meters and the logger of the addon") {
            withScope { scope ->
                val tracer = RecordingTracer()
                val logger = RecordingLogger()
                val host = testHost(scope) {
                    this.logger = logger
                    telemetry { this.tracer = tracer }
                    install(Kontext) { profile = Profiles.MOCK }
                }
                host.start().failureOrNull() shouldBe null
                val start = tracer.spans.single { span -> span.operation == "kontext.start" }
                start.attributes["kontext.profile"] shouldBe "mock"
                val started = logger.records.single { record -> record.message == STARTED }
                started.logger.toString() shouldStartWith "kaddon.addon.com.davils.kortex.kontext"
                val families = host.meters.snapshot().families
                families.map { family -> family.descriptor.name.toString() } shouldContain "kontext.container.state"
                val _ = host.stop()
            }
        }
    }

    context("a start that fails") {
        test("fails the start of the addon and closes the container when a declaration fails") {
            withScope { scope ->
                val captured = CompletableDeferred<Container>()
                val host = testHost(scope) {
                    install(Gateways)
                    install(Kontext) {
                        bind(Gateways) { _ ->
                            val _ = captured.complete(this)
                            error("refused")
                        }
                    }
                }
                val outcome = host.start()
                val failure = outcome.failureOrNull().shouldBeInstanceOf<StartFailure.AddonFailed>()
                failure.addon shouldBe Kontext.id
                failure.cause shouldBe IllegalStateException::class
                host.addons.find(Kontext) shouldBe null
                captured.await().state.value shouldBe ContainerState.Closed
                val _ = host.stop()
            }
        }

        test("fails the start of the addon when the container refuses a bound instance") {
            withScope { scope ->
                val host = testHost(scope) {
                    install(Gateways)
                    install(Kontext) {
                        modules(gateways)
                        bind(Gateways)
                    }
                }
                val outcome = host.start()
                val failure = outcome.failureOrNull().shouldBeInstanceOf<StartFailure.AddonFailed>()
                failure.addon shouldBe Kontext.id
                host.addons.find(Kontext) shouldBe null
                val _ = host.stop()
            }
        }

        test("closes the container when the start runs out of time") {
            withScope { scope ->
                val captured = CompletableDeferred<Container>()
                val host = testHost(scope) {
                    timeouts { start = 200.milliseconds }
                    install(Gateways)
                    install(Kontext) {
                        bind(Gateways) { _ ->
                            val _ = captured.complete(this)
                            awaitCancellation()
                        }
                    }
                }
                val outcome = host.start()
                val failure = outcome.failureOrNull().shouldBeInstanceOf<StartFailure.TimedOut>()
                failure.addon shouldBe Kontext.id
                failure.phase shouldBe StartPhase.Start
                captured.await().state.value shouldBe ContainerState.Closed
                val _ = host.stop()
            }
        }
    }
})
