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

import com.davils.kaddon.testing.RecordingLogger
import com.davils.kaddon.testing.RecordingTracer
import com.davils.knot.failure.failures
import com.davils.knot.shutdown.log.FailureLogging
import com.davils.knot.shutdown.shutdown
import com.davils.kollect.core.meterRegistry
import com.davils.kollect.core.trace.Tracer
import com.davils.konfetti.core.eventBus
import com.davils.kore.core.validation.violation.ViolationCode
import com.davils.kore.core.version.SemanticVersion
import com.davils.kortex.core.fixture.StoppedClock
import com.davils.kortex.core.fixture.awaitChildrenOf
import com.davils.kortex.core.fixture.named
import com.davils.kortex.core.fixture.problemsOf
import com.davils.kortex.core.kontext.fixture.withScope
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.maps.shouldContainExactly
import io.kotest.matchers.shouldBe
import kotlin.time.Duration
import kotlin.time.TestTimeSource
import com.davils.kaddon.core.ViolationCodes as HostViolationCodes
import com.davils.knot.failure.FailureViolationCodes as HandlerViolationCodes

private const val BROKEN: String = "broken"
private const val IDENTITY: String = "identity"

private val reserved: String = ViolationCodes.RESERVED.value

class ServiceBuilderTest : FunSpec({
    context("the description of a service") {
        test("needs an identity") {
            withScope { scope ->
                val problems = problemsOf(scope) {}
                problems shouldContainExactly mapOf(IDENTITY to HostViolationCodes.MISSING_IDENTITY.value)
            }
        }

        test("reports the problems of every block at once") {
            withScope { scope ->
                val problems = problemsOf(scope) {
                    identity { name = "Not A Label" }
                    shutdown { gracePeriod = Duration.ZERO }
                    failure { degradedAt = 0 }
                }
                problems["identity.name"] shouldBe HostViolationCodes.INVALID_NAME.value
                problems["identity.version"] shouldBe HostViolationCodes.MISSING_VERSION.value
                problems["shutdown.gracePeriod"] shouldBe "knot.shutdown.invalid-grace-period"
                problems["failure.degradedAt"] shouldBe HandlerViolationCodes.INVALID_LIMIT.value
                problems["shutdown.name"] shouldBe null
            }
        }

        test("refuses a block that is declared twice") {
            withScope { scope ->
                val problems = problemsOf(scope) {
                    named()
                    identity {}
                    telemetry {}
                    telemetry {}
                    shutdown {}
                    shutdown {}
                    failure {}
                    failure {}
                    kaddon {}
                    kaddon {}
                }
                val blocks = listOf(IDENTITY, "telemetry", "shutdown", "failure", "kaddon")
                problems shouldContainExactly blocks.associateWith { ViolationCode.DUPLICATE.value }
            }
        }

        test("refuses an identity that only the host declares") {
            withScope { scope ->
                val problems = problemsOf(scope) {
                    kaddon {
                        identity {
                            name = "orders"
                            version = SemanticVersion(major = 1, minor = 0, patch = 0)
                        }
                    }
                }
                problems shouldContainExactly mapOf(IDENTITY to ViolationCodes.MISPLACED_IDENTITY.value)
            }
        }

        test("cannot be changed once it was evaluated") {
            withScope { scope ->
                val kept = mutableListOf<ServiceBuilder>()
                val service = kortex(scope) {
                    named()
                    kept += this
                }
                shouldThrow<IllegalStateException> { kept.single().shutdown {} }
                val _ = service.stop()
            }
        }
    }

    context("what the service sets itself") {
        test("cannot be replaced in the host") {
            withScope { scope ->
                val problems = problemsOf(scope) {
                    named()
                    kaddon {
                        shutdown = shutdown(scope)
                        logger = RecordingLogger()
                        telemetry {}
                    }
                }
                problems shouldContainExactly mapOf(
                    "kaddon.shutdown" to reserved,
                    "kaddon.logger" to reserved,
                    "telemetry" to ViolationCode.DUPLICATE.value,
                )
            }
        }

        test("cannot be replaced in the telemetry") {
            withScope { scope ->
                failures(scope).use { other ->
                    val problems = problemsOf(scope) {
                        named()
                        telemetry { failures = other }
                    }
                    problems shouldContainExactly mapOf("telemetry.failures" to reserved)
                }
            }
        }

        test("cannot be replaced in the shutdown") {
            withScope { scope ->
                val other = TestTimeSource()
                val problems = problemsOf(scope) {
                    named()
                    shutdown {
                        name = "other"
                        events = null
                        meters = null
                        tracer = RecordingTracer()
                        clock = StoppedClock
                        timeSource = other
                        logging {}
                    }
                }
                val values = listOf("name", "events", "meters", "tracer", "clock", "timeSource")
                val expected = values.associate { value -> "shutdown.$value" to reserved }
                problems shouldContainExactly expected + ("shutdown.logging" to ViolationCode.DUPLICATE.value)
            }
        }

        test("cannot be replaced in the failure handler") {
            withScope { scope ->
                val bus = eventBus(scope)
                val problems = problemsOf(scope) {
                    named()
                    telemetry { tracer = RecordingTracer() }
                    failure {
                        events = bus
                        meters = meterRegistry()
                        tracer = Tracer.None
                        clock = StoppedClock
                        shutdown = shutdown(scope)
                        logging {}
                    }
                }
                val values = listOf("events", "meters", "tracer", "clock", "shutdown")
                val expected = values.associate { value -> "failure.$value" to reserved }
                problems shouldContainExactly expected + ("failure.logging" to ViolationCode.DUPLICATE.value)
            }
        }
    }

    context("a refused description") {
        test("leaves no coroutine behind") {
            withScope { scope ->
                val _ = problemsOf(scope) {}
                awaitChildrenOf(scope)
            }
        }

        test("leaves no coroutine behind when a block throws") {
            withScope { scope ->
                val cause = shouldThrow<IllegalStateException> {
                    kortex(scope) {
                        named()
                        kaddon { error(BROKEN) }
                    }
                }
                cause.message shouldBe BROKEN
                awaitChildrenOf(scope)
            }
        }

        test("leaves no coroutine behind when the identity throws") {
            withScope { scope ->
                val cause = shouldThrow<IllegalStateException> { kortex(scope) { identity { error(BROKEN) } } }
                cause.message shouldBe BROKEN
                awaitChildrenOf(scope)
            }
        }

        test("refuses a task of the service that takes the name of one of its own") {
            withScope { scope ->
                val problems = problemsOf(scope) {
                    named()
                    shutdown { release { task("kortex.orders.failures-close") { action {} } } }
                }
                problems.keys.single().startsWith("shutdown.") shouldBe true
            }
        }
    }

    context("the validated description") {
        test("tells how much of a failure the log shows") {
            val configuration = ServiceConfiguration(FailureLogging.Full)
            configuration.toString() shouldBe "ServiceConfiguration(failureDetail=Full)"
        }
    }
})
