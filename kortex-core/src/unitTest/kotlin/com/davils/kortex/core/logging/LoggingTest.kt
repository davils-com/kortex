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

package com.davils.kortex.core.logging

import com.davils.kaddon.core.HostState
import com.davils.kaddon.core.LoadFailure
import com.davils.kaddon.core.health.HealthStatus
import com.davils.kheck.core.health.HealthRules
import com.davils.kheck.core.sink.custom.sink
import com.davils.kheck.testing.CapturingSink
import com.davils.kheck.testing.SinkCall
import com.davils.knot.failure.FailureOrigin
import com.davils.knot.shutdown.log.FailureLogging
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.validation.report.ValidationException
import com.davils.kore.core.validation.violation.ViolationCode
import com.davils.kore.core.version.SemanticVersion
import com.davils.kore.kheck.LogLevel
import com.davils.kore.kheck.error
import com.davils.kortex.core.Service
import com.davils.kortex.core.ServiceBuilder
import com.davils.kortex.core.kortex
import io.kotest.assertions.nondeterministic.eventually
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val MEMORY: String = "memory"

private const val CUSTOMER: String = "customer-4711"

private fun logged(scope: CoroutineScope, configure: ServiceBuilder.() -> Unit): Service = kortex(scope) {
    identity {
        name = "orders"
        version = SemanticVersion(major = 1, minor = 0, patch = 0)
    }
    configure()
}

private suspend fun withScope(block: suspend (CoroutineScope) -> Unit) {
    val scope = CoroutineScope(SupervisorJob())
    try {
        block(scope)
    } finally {
        scope.cancel()
    }
}

class LoggingTest : FunSpec({
    context("the logging of a service with kheck") {
        test("writes every record up to the stop of the host and then closes its sinks") {
            withScope { scope ->
                val sink = CapturingSink()
                val service = logged(scope) { kaddon { install(Logging) { kheck { sink(MEMORY, sink) } } } }
                service.start().failureOrNull() shouldBe null
                service.stop().isClean shouldBe true
                sink.messages shouldContainAll listOf(
                    "The service was assembled",
                    "The host started",
                    "The host is stopping",
                    "The host stopped",
                )
                sink.history.last() shouldBe SinkCall.Close
            }
        }

        test("shows the type of a failure and never its message") {
            withScope { scope ->
                val sink = CapturingSink()
                val service = logged(scope) { kaddon { install(Logging) { kheck { sink(MEMORY, sink) } } } }
                val _ = service.failures.report(IllegalStateException(CUSTOMER), FailureOrigin.Job("import"))
                val _ = service.stop()
                val text = sink.texts.joinToString()
                text shouldContain "IllegalStateException"
                text shouldNotContain CUSTOMER
            }
        }

        test("shows the whole failure when the service asks for it") {
            withScope { scope ->
                val sink = CapturingSink()
                val service = logged(scope) {
                    failureDetail = FailureLogging.Full
                    kaddon { install(Logging) { kheck { sink(MEMORY, sink) } } }
                }
                val _ = service.failures.report(IllegalStateException(CUSTOMER), FailureOrigin.Job("import"))
                val _ = service.stop()
                sink.texts.joinToString() shouldContain CUSTOMER
            }
        }

        test("keeps to the levels of the block") {
            withScope { scope ->
                val sink = CapturingSink()
                val service = logged(scope) {
                    kaddon {
                        install(Logging) {
                            kheck {
                                level = LogLevel.Error
                                sink(MEMORY, sink)
                            }
                        }
                    }
                }
                service.logger.isEnabled(LogLevel.Info) shouldBe false
                service.logger.isEnabled(LogLevel.Error) shouldBe true
                val _ = service.stop()
                sink.messages shouldBe emptyList()
            }
        }

        test("hands out the logging of kheck, whose levels change while it runs") {
            withScope { scope ->
                val sink = CapturingSink()
                val service = logged(scope) { kaddon { install(Logging) { kheck { sink(MEMORY, sink) } } } }
                service.start().failureOrNull() shouldBe null
                val logging = checkNotNull(service.host.addons.find(Logging))
                service.logger.isEnabled(LogLevel.Debug) shouldBe false
                logging.levels.set("", LogLevel.Debug)
                service.logger.isEnabled(LogLevel.Debug) shouldBe true
                val _ = service.stop()
                logging.isClosed shouldBe true
            }
        }

        test("reports its problems under its id and leaves nothing behind") {
            withScope { scope ->
                val refused = shouldThrow<ValidationException> {
                    logged(scope) { kaddon { install(Logging) { kheck { logger("com.acme") { sinks("missing") } } } } }
                }
                val paths = refused.report.violations.map { found -> found.path.toString() }
                paths.all { path -> path.startsWith("addons[\"com.davils.kortex.logging\"]") } shouldBe true
                val children = scope.coroutineContext.job.children
                children.toList().joinAll()
            }
        }

        test("is reloaded with another configuration while the host runs") {
            withScope { scope ->
                val first = CapturingSink()
                val second = CapturingSink()
                val service = logged(scope) { kaddon { install(Logging) { kheck { sink(MEMORY, first) } } } }
                service.start().failureOrNull() shouldBe null
                val reloaded = service.host.reload(Logging) { kheck { sink(MEMORY, second) } }
                reloaded.failureOrNull() shouldBe null
                service.stop().isClean shouldBe true
                first.history.last() shouldBe SinkCall.Close
                second.messages shouldContain "The host stopped"
            }
        }

        test("is refused when it is loaded with a wrong configuration, and the host runs on") {
            withScope { scope ->
                val service = logged(scope) {}
                service.start().failureOrNull() shouldBe null
                val loaded = service.host.load(Logging) { kheck { logger("com.acme") { sinks("missing") } } }
                loaded.failureOrNull().shouldBeInstanceOf<LoadFailure.StartFailed>()
                service.host.state.value shouldBe HostState.Running
                val _ = service.stop()
            }
        }

        test("tells the health of kheck") {
            withScope { scope ->
                val sink = CapturingSink()
                val service = logged(scope) { kaddon { install(Logging) { kheck { sink(MEMORY, sink) } } } }
                service.start().failureOrNull() shouldBe null
                service.host.health().status shouldBe HealthStatus.Up
                sink.fail(IllegalStateException("broken"))
                service.logger.error { "Nobody writes this" }
                eventually(20.seconds) {
                    val health = service.host.health()
                    health.status shouldNotBe HealthStatus.Up
                }
                val _ = service.stop()
            }
        }

        test("degrades the service and never takes it down when a rule says that the logging is down") {
            withScope { scope ->
                val service = logged(scope) {
                    kaddon {
                        install(Logging) {
                            kheck { healthRules = listOf(HealthRules.threshold(name = "always", downAt = 0.0) { 0.0 }) }
                        }
                    }
                }
                service.start().failureOrNull() shouldBe null
                val health = service.host.health()
                val own = health.addons.single { addon -> addon.addon == Logging.id }
                own.status shouldBe HealthStatus.Degraded
                val _ = service.stop()
            }
        }
    }

    context("the configuration of the logging") {
        test("refuses a timeout that is no wait and a second block of kheck") {
            val builder = LoggingBuilder()
            builder.closeTimeout = Duration.INFINITE
            builder.kheck {}
            builder.kheck {}
            val codes = builder.validate().violations.map { found -> found.code }
            codes shouldBe listOf(ViolationCodes.INVALID_CLOSE_TIMEOUT, ViolationCode.DUPLICATE)
            val hasty = LoggingBuilder()
            hasty.closeTimeout = Duration.ZERO
            hasty
                .validate()
                .violations
                .single()
                .code shouldBe ViolationCodes.INVALID_CLOSE_TIMEOUT
        }

        test("shows its timeout and whether kheck is configured") {
            val configuration = LoggingBuilder().build()
            configuration.toString() shouldBe "LoggingConfiguration(level=Trace, closeTimeout=5s, isConfigured=false)"
        }
    }
})
