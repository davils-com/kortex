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

package com.davils.kortex.network.server.internal.admission

import com.davils.kapi.runtime.server.admission.AdmissionDecision
import com.davils.kollect.core.health.Health
import com.davils.kollect.core.health.HealthStatus
import com.davils.kore.core.concurrency.Criticality
import com.davils.kortex.core.Rejection
import com.davils.kortex.core.deadline.CallDeadline
import com.davils.kortex.network.server.AdmissionMode
import com.davils.kortex.network.server.Exposure
import com.davils.kortex.network.server.OperationGuard
import com.davils.kortex.network.server.ServerEvent
import com.davils.kortex.network.server.internal.admission.fixture.GATEWAY_TIMEOUT
import com.davils.kortex.network.server.internal.admission.fixture.OK
import com.davils.kortex.network.server.internal.admission.fixture.UNAVAILABLE
import com.davils.kortex.network.server.internal.admission.fixture.admitting
import com.davils.kortex.network.server.internal.admission.fixture.ask
import com.davils.kortex.network.server.internal.admission.fixture.failing
import com.davils.kortex.network.server.internal.admission.fixture.headersAsking
import com.davils.kortex.network.server.internal.admission.fixture.limitOf
import com.davils.kortex.network.server.internal.admission.fixture.operationOf
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val RETRY_AFTER: String = "Retry-After"
private const val FORBIDDEN: Int = 403
private const val MAX_RETRY_SECONDS: Int = 3

private fun AdmissionDecision.admitted(): AdmissionDecision.Admitted = shouldBeInstanceOf<AdmissionDecision.Admitted>()

private fun AdmissionDecision.refused(): AdmissionDecision.Rejected = shouldBeInstanceOf<AdmissionDecision.Rejected>()

class ListenerAdmissionTest : FunSpec({
    context("a listener that enforces its limit") {
        test("admits calls up to its limit and refuses the next as overloaded, to be retried in a second or more") {
            admitting {
                val admission = admissionOf(limitOf(limit = 1))
                admission.ask(operationOf()).admitted()
                val refused = admission.ask(operationOf()).refused()
                refused.status shouldBe UNAVAILABLE
                refused.headers shouldContain (Rejection.HEADER to Rejection.Overload.token)
                refused.headers shouldContain (RETRY_AFTER to "1")
                rejected() shouldBe 1.0
                refused() shouldBe 1.0
            }
        }

        test("admits again once a call completes") {
            admitting {
                val admission = admissionOf(limitOf(limit = 1))
                val first = admission.ask(operationOf()).admitted()
                first.permit.complete(handlerDuration = 5.milliseconds, status = OK)
                admission.ask(operationOf()).admitted()
            }
        }

        test("asks for one to three seconds and waits one when the randomness fails") {
            admitting {
                val admission = admissionOf(limitOf(limit = 1), entropy = failing)
                admission.ask(operationOf())
                admission.ask(operationOf()).refused().headers shouldContain (RETRY_AFTER to "1")
                val drawing = admissionOf(limitOf(limit = 1), entropy = { Long.MAX_VALUE })
                drawing.ask(operationOf())
                val refused = drawing.ask(operationOf()).refused()
                val waited = refused.headers.first { (name, _) -> name == RETRY_AFTER }
                (waited.second.toInt() in 1..MAX_RETRY_SECONDS) shouldBe true
            }
        }

        test("lets critical-plus calls past the limit and holds permits back for them once even that is used up") {
            admitting {
                val admission = admissionOf(limitOf(limit = 1, probes = 1))
                val probe = operationOf(name = "ready", criticality = Criticality.CriticalPlus)
                admission.ask(operationOf()).admitted()
                admission.ask(operationOf()).refused()
                admission.ask(probe).admitted()
                admission.ask(probe).admitted()
                admission.ask(probe).refused().status shouldBe UNAVAILABLE
            }
        }

        test("serves streams from permits of their own") {
            admitting {
                val admission = admissionOf(limitOf(limit = 1, streams = 1))
                val watch = operationOf(name = "watch", isStreaming = true)
                admission.ask(operationOf()).admitted()
                val stream = admission.ask(watch).admitted()
                admission.ask(watch).refused()
                stream.permit.release()
                admission.ask(watch).admitted()
            }
        }

        test("refuses a call a caller lowered once less room is left than its level may use") {
            admitting {
                val admission = admissionOf(limitOf(limit = 4))
                repeat(times = 3) { admission.ask(operationOf()).admitted() }
                admission.ask(operationOf(), headersAsking("sheddable")).refused()
                admission.ask(operationOf(), headersAsking("critical")).admitted()
            }
        }

        test("refuses a call whose deadline is shorter than its operation usually takes") {
            admitting {
                val admission = admissionOf(limitOf(limit = 4), estimates = Estimates(time, minimumSamples = 1))
                val measured = admission.ask(operationOf()).admitted()
                measured.permit.complete(handlerDuration = 50.milliseconds, status = OK)
                val short = CallDeadline.after(budget = 10.milliseconds, timeSource = time)
                val refused = withContext(short) { admission.ask(operationOf()).refused() }
                refused.status shouldBe GATEWAY_TIMEOUT
                refused.headers shouldBe listOf(Rejection.HEADER to Rejection.Deadline.token)
                val long = CallDeadline.after(budget = 1.seconds, timeSource = time)
                withContext(long) { admission.ask(operationOf()).admitted() }
                admission.ask(operationOf(name = "unmeasured")).admitted()
                withContext(short) { admission.ask(operationOf(name = "unmeasured")).admitted() }
            }
        }

        test("admits calls with a short deadline again after a slow spell though no other calls arrive") {
            admitting {
                val admission = admissionOf(limitOf(limit = 4), estimates = Estimates(time, minimumSamples = 1))
                repeat(Estimates.WINDOW) {
                    val slow = admission.ask(operationOf()).admitted()
                    slow.permit.complete(handlerDuration = 1.seconds, status = OK)
                }
                val probes = Estimates.WINDOW / 2 + 1
                repeat(probes) {
                    val short = CallDeadline.after(budget = 1.seconds / 2, timeSource = time)
                    withContext(short) { admission.ask(operationOf()).refused() }
                    time += Estimates.PROBE_INTERVAL
                    val probe = CallDeadline.after(budget = 1.seconds / 2, timeSource = time)
                    val admitted = withContext(probe) { admission.ask(operationOf()).admitted() }
                    admitted.permit.complete(handlerDuration = 5.milliseconds, status = OK)
                }
                val served = CallDeadline.after(budget = 1.seconds / 2, timeSource = time)
                repeat(times = 3) { withContext(served) { admission.ask(operationOf()).admitted() } }
            }
        }

        test("leaves the wait for the body out of what it learns") {
            admitting {
                val estimates = Estimates(time, minimumSamples = 1)
                val admission = admissionOf(limitOf(limit = 4), estimates = estimates)
                val waiting = BodyWaiting()
                val sent = withContext(waiting) { admission.ask(operationOf()).admitted() }
                waiting.add(8.seconds)
                sent.permit.complete(handlerDuration = 8.seconds + 10.milliseconds, status = OK)
                estimates.of(operationOf().name) shouldBe 10.milliseconds
            }
        }

        test("reports when it starts and stops shedding, and leaves deadlines out of it") {
            admitting {
                val admission = admissionOf(limitOf(limit = 1), exposure = Exposure.Public)
                val held = admission.ask(operationOf()).admitted()
                admission.ask(operationOf()).refused()
                awaitEvents(count = 1)
                held.permit.complete(handlerDuration = 1.milliseconds, status = OK)
                time += 11.seconds
                admission.ask(operationOf()).admitted()
                awaitEvents(count = 2)
                seen.map { event -> event.toString() } shouldBe listOf(
                    "SheddingStarted(Public)",
                    "SheddingStopped(Public)",
                )
                seen.first().shouldBeInstanceOf<ServerEvent.SheddingStarted>().exposure shouldBe Exposure.Public
                seen.last().shouldBeInstanceOf<ServerEvent.SheddingStopped>().exposure shouldBe Exposure.Public
                admission.isDegraded shouldBe false
            }
        }
    }

    context("the guards of the operations") {
        test("refuse a call with 403 when one refuses or fails, even while the admission is off") {
            admitting {
                val refusing = OperationGuard { operation, _ -> operation != "refund" }
                val failing = OperationGuard { _, _ -> error("broken") }
                val admission = admissionOf(limitOf(limit = 4, mode = AdmissionMode.Off), guards = listOf(refusing))
                admission.ask(operationOf(name = "pay")).admitted()
                admission.ask(operationOf(name = "refund")).refused().status shouldBe FORBIDDEN
                val broken = admissionOf(limitOf(limit = 4), guards = listOf(failing))
                broken.ask(operationOf()).refused().status shouldBe FORBIDDEN
            }
        }
    }

    context("the health of the admission") {
        test("is degraded while a listener is overloaded and up otherwise") {
            admissionHealth(isOverloaded = true).status shouldBe HealthStatus.Degraded
            admissionHealth(isOverloaded = false) shouldBe Health.Up
        }
    }

    context("a listener that observes") {
        test("lets through what it would refuse, but counts it") {
            admitting {
                val admission = admissionOf(limitOf(limit = 1, mode = AdmissionMode.Observe))
                admission.ask(operationOf()).admitted()
                val passed = admission.ask(operationOf()).admitted()
                passed.permit.complete(handlerDuration = 1.milliseconds, status = OK)
                passed.permit.release()
                rejected() shouldBe 1.0
                refused() shouldBe 0.0
            }
        }
    }

    context("a listener whose admission is off") {
        test("admits every call and counts nothing") {
            admitting {
                val admission = admissionOf(limitOf(limit = 1, mode = AdmissionMode.Off))
                repeat(times = 3) { admission.ask(operationOf()).admitted() }
                rejected() shouldBe 0.0
            }
        }
    }
})
