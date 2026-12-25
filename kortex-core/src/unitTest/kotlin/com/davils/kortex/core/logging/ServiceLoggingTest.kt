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

import com.davils.kaddon.core.addon.AddonId
import com.davils.kaddon.testing.testHost
import com.davils.knot.failure.FailureOrigin
import com.davils.knot.shutdown.log.FailureLogging
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.validation.report.ValidationException
import com.davils.kore.kheck.LogLevel
import com.davils.kore.kheck.info
import com.davils.kortex.core.fixture.LOGGING_ID
import com.davils.kortex.core.fixture.RecordingLogging
import com.davils.kortex.core.fixture.RecordingProcess
import com.davils.kortex.core.fixture.awaitChildrenOf
import com.davils.kortex.core.fixture.described
import com.davils.kortex.core.fixture.loggingAddon
import com.davils.kortex.core.fixture.named
import com.davils.kortex.core.fixture.problemsOf
import com.davils.kortex.core.fixture.processAddon
import com.davils.kortex.core.fixture.refusal
import com.davils.kortex.core.kontext.fixture.withScope
import io.kotest.assertions.nondeterministic.eventually
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.comparables.shouldBeLessThanOrEqualTo
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeSameInstanceAs
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val STOPPED: String = "The host stopped"
private const val EXCESSIVE: Int = 300

class ServiceLoggingTest : FunSpec({
    context("the logging an addon brings") {
        test("carries every record, also those written before it opened") {
            withScope { scope ->
                val logging = RecordingLogging()
                val service = described(scope) { kaddon { install(loggingAddon(logging)) } }
                logging.messages shouldContainAll listOf("A topic was declared", "The service was assembled")
                service.start().failureOrNull() shouldBe null
                val _ = service.failures.report(IllegalStateException("secret"), FailureOrigin.Job("import"))
                val _ = service.stop()
                val records = logging.logger.records
                val names = records.map { record -> record.logger.value }
                names shouldContainAll listOf("kortex.service", "kaddon.host", "events.topics", "shutdown", "failure")
                records.none { record -> "$record".contains("secret") } shouldBe true
            }
        }

        test("tells how many of the records before it were dropped") {
            withScope { scope ->
                val logging = RecordingLogging()
                val service = described(scope) {
                    kaddon {
                        install(loggingAddon(logging))
                        repeat(EXCESSIVE) { index -> logger.info { "early $index" } }
                    }
                }
                logging.messages shouldContain "Records were dropped before the logging opened"
                val _ = service.stop()
            }
        }

        test("opens once with the meters and clocks of the service") {
            withScope { scope ->
                val logging = RecordingLogging()
                val service = described(scope) { kaddon { install(loggingAddon(logging)) } }
                val context = logging.contexts.value.single()
                context.meters shouldBeSameInstanceAs service.host.meters
                context.timeSource shouldBeSameInstanceAs service.host.timeSource
                context.toString() shouldBe "LoggingContext"
                val _ = service.stop()
            }
        }

        test("closes after the host stopped and after every flushing task of the service") {
            withScope { scope ->
                val logging = RecordingLogging()
                val service = described(scope) {
                    kaddon { install(loggingAddon(logging)) }
                    shutdown {
                        flush {
                            task("metrics") {
                                action {
                                    delay(50.milliseconds)
                                    logging.logger.info { "The metrics were flushed" }
                                }
                            }
                        }
                    }
                }
                service.start().failureOrNull() shouldBe null
                service.stop().isClean shouldBe true
                val written = logging.messagesAtClose.value.shouldNotBeNull()
                written shouldContainAll listOf(STOPPED, "The metrics were flushed")
                logging.budgets.value.single() shouldBeLessThanOrEqualTo 3.seconds
            }
        }

        test("shows as much of a failure as the service says") {
            withScope { scope ->
                val service = described(scope) { failureDetail = FailureLogging.Full }
                service.failures.configuration.logging.failures shouldBe FailureLogging.Full
                service.shutdown.configuration.logging.failures shouldBe FailureLogging.Full
                val _ = service.stop()
            }
        }

        test("closes again when another addon is refused after it opened") {
            withScope { scope ->
                val logging = RecordingLogging()
                val _ = problemsOf(scope) {
                    named()
                    kaddon {
                        install(loggingAddon(logging))
                        install(processAddon(RecordingProcess(bindFailure = refusal())))
                    }
                }
                awaitChildrenOf(scope)
                logging.budgets.value shouldBe listOf(3.seconds)
            }
        }
    }

    context("an addon that brings a logging") {
        test("is refused under its id for what it finds when it opens") {
            withScope { scope ->
                val problems = problemsOf(scope) {
                    named()
                    kaddon { install(loggingAddon(RecordingLogging(openFailure = refusal()))) }
                }
                problems.keys shouldBe setOf("addons[\"$LOGGING_ID\"].sinks")
            }
        }

        test("is refused next to another one") {
            withScope { scope ->
                val problems = problemsOf(scope) {
                    named()
                    kaddon {
                        install(loggingAddon(RecordingLogging()))
                        install(loggingAddon(RecordingLogging(), id = "com.acme.other"))
                    }
                }
                problems.keys shouldBe setOf("addons[\"com.acme.other\"]")
            }
        }

        test("is refused in a host without a service") {
            withScope { scope ->
                shouldThrow<ValidationException> { testHost(scope) { install(loggingAddon(RecordingLogging())) } }
            }
        }
    }

    context("a logging that changes while the host runs") {
        test("is closed when it is unloaded and opened when it is loaded") {
            withScope { scope ->
                val first = RecordingLogging()
                val service = described(scope) { kaddon { install(loggingAddon(first)) } }
                service.start().failureOrNull() shouldBe null
                service.host.unload(AddonId(LOGGING_ID)).failureOrNull() shouldBe null
                eventually(20.seconds) { first.budgets.value.size shouldBe 1 }
                service.logger.isEnabled(LogLevel.Error) shouldBe false
                service.logger.info { "Nobody listens" }
                val second = RecordingLogging()
                service.host.load(loggingAddon(second)).failureOrNull() shouldBe null
                eventually(20.seconds) { second.contexts.value.size shouldBe 1 }
                service.logger.info { "Somebody listens" }
                service.stop().isClean shouldBe true
                first.messages shouldNotContain "Nobody listens"
                second.messages shouldContain "Somebody listens"
                second.messagesAtClose.value.shouldNotBeNull() shouldContain STOPPED
            }
        }

        test("moves to the new one when it is reloaded") {
            withScope { scope ->
                val first = RecordingLogging()
                val second = RecordingLogging()
                val service = described(scope) { kaddon { install(loggingAddon(first)) } }
                service.start().failureOrNull() shouldBe null
                service.host.reload(loggingAddon(second)).failureOrNull() shouldBe null
                eventually(20.seconds) {
                    first.budgets.value.size shouldBe 1
                    second.contexts.value.size shouldBe 1
                }
                val _ = service.stop()
                second.messages shouldContain STOPPED
            }
        }

        test("leaves the service without a log when the new one cannot open") {
            withScope { scope ->
                val service = described(scope)
                service.start().failureOrNull() shouldBe null
                val broken = RecordingLogging(openFailure = IllegalStateException("broken"))
                val _ = service.host.load(loggingAddon(broken))
                service.logger.isEnabled(LogLevel.Error) shouldBe false
                service.stop().isClean shouldBe true
            }
        }
    }
})
