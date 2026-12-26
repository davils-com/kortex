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

import com.davils.kore.core.concurrency.Criticality
import com.davils.kortex.network.server.internal.admission.fixture.GATEWAY_TIMEOUT
import com.davils.kortex.network.server.internal.admission.fixture.OK
import com.davils.kortex.network.server.internal.admission.fixture.UNAVAILABLE
import com.davils.kortex.network.server.internal.admission.fixture.admitting
import com.davils.kortex.network.server.internal.admission.fixture.limitOf
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

private const val OPERATION: String = "work"

class LimitedPermitTest : FunSpec({
    context("the end of a call") {
        test("teaches the limit and the estimate the time of a handler that answered") {
            admitting {
                val limiter = limiterOf(limitOf(limit = 4))
                val estimates = Estimates(time, minimumSamples = 1)
                val permit = LimitedPermit(
                    limiter.tryAcquire(Criticality.Critical).shouldNotBeNull(),
                    OPERATION,
                    estimates,
                )
                permit.complete(handlerDuration = 20.milliseconds, status = OK)
                limiter.snapshot().succeeded shouldBe 1L
                estimates.of(OPERATION) shouldBe 20.milliseconds
            }
        }

        test("counts an answer of an overloaded or late dependency as a drop") {
            admitting {
                val limiter = limiterOf(limitOf(limit = 4))
                val estimates = Estimates(time, minimumSamples = 1)
                listOf(UNAVAILABLE, GATEWAY_TIMEOUT).forEach { status ->
                    val acquired = limiter.tryAcquire(Criticality.Critical).shouldNotBeNull()
                    LimitedPermit(
                        acquired,
                        OPERATION,
                        estimates,
                    ).complete(handlerDuration = 5.milliseconds, status = status)
                }
                limiter.snapshot().dropped shouldBe 2L
                estimates.of(OPERATION).shouldBeNull()
            }
        }

        test("teaches the time without the wait for the body and ignores a handler that did nothing but wait") {
            admitting {
                val limiter = limiterOf(limitOf(limit = 4))
                val estimates = Estimates(time, minimumSamples = 1)
                val waiting = BodyWaiting()
                waiting.add(20.milliseconds)
                val idle = LimitedPermit(
                    permit = limiter.tryAcquire(Criticality.Critical).shouldNotBeNull(),
                    operation = OPERATION,
                    estimates = estimates,
                    waiting = waiting,
                )
                idle.complete(handlerDuration = 20.milliseconds, status = OK)
                limiter.snapshot().ignored shouldBe 1L
                estimates.of(OPERATION).shouldBeNull()
                val working = LimitedPermit(
                    permit = limiter.tryAcquire(Criticality.Critical).shouldNotBeNull(),
                    operation = OPERATION,
                    estimates = estimates,
                    waiting = waiting,
                )
                working.complete(handlerDuration = 25.milliseconds, status = OK)
                limiter.snapshot().succeeded shouldBe 1L
                estimates.of(OPERATION) shouldBe 5.milliseconds
            }
        }

        test("ignores a call whose handler never ran or that was cancelled") {
            admitting {
                val limiter = limiterOf(limitOf(limit = 4))
                val estimates = Estimates(time, minimumSamples = 1)
                val unrun = LimitedPermit(
                    limiter.tryAcquire(Criticality.Critical).shouldNotBeNull(),
                    OPERATION,
                    estimates,
                )
                unrun.complete(handlerDuration = Duration.ZERO, status = OK)
                val cancelled = LimitedPermit(
                    limiter.tryAcquire(Criticality.Critical).shouldNotBeNull(),
                    OPERATION,
                    estimates,
                )
                cancelled.release()
                limiter.snapshot().ignored shouldBe 2L
                limiter.inFlight shouldBe 0
            }
        }
    }
})
