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

package com.davils.kortex.core.process

import com.davils.kaddon.core.StartFailure
import com.davils.kaddon.core.addon.AddonId
import com.davils.kaddon.core.addon.createAddon
import com.davils.kaddon.testing.testHost
import com.davils.knot.failure.FailureOrigin
import com.davils.knot.shutdown.ShutdownReason
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.validation.report.ValidationException
import com.davils.kore.kheck.LogLevel
import com.davils.kortex.core.fixture.PROCESS_ID
import com.davils.kortex.core.fixture.RecordingLogging
import com.davils.kortex.core.fixture.RecordingProcess
import com.davils.kortex.core.fixture.awaitChildrenOf
import com.davils.kortex.core.fixture.described
import com.davils.kortex.core.fixture.loggingAddon
import com.davils.kortex.core.fixture.named
import com.davils.kortex.core.fixture.ownJob
import com.davils.kortex.core.fixture.problemsOf
import com.davils.kortex.core.fixture.processAddon
import com.davils.kortex.core.fixture.refusal
import com.davils.kortex.core.kontext.fixture.withScope
import io.kotest.assertions.nondeterministic.eventually
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.matchers.types.shouldBeSameInstanceAs
import kotlin.time.Duration.Companion.seconds

private const val BIND: String = "bind"

private const val REPORT: String = "report"

private const val RELEASE: String = "release"

private const val BROKEN: String = "broken"

private const val SECRET: String = "s3cr3t"

private fun RecordingLogging.processField(): String {
    val assembled = logger.records.single { record -> record.message == "The service was assembled" }
    return "${assembled.fields["process"]}"
}

class ServiceProcessTest : FunSpec({
    context("the tie an addon brings") {
        test("is made before anything starts and given back once the shutdown ended") {
            withScope { scope ->
                val process = RecordingProcess()
                val service = described(scope) {
                    kaddon { install(processAddon(process)) }
                    shutdown { flush { task("last") { action { process.record("last") } } } }
                }
                service.process shouldBeSameInstanceAs process
                process.context?.shutdown shouldBeSameInstanceAs service.shutdown
                process.failures shouldBeSameInstanceAs service.failures
                process.steps.value shouldBe listOf(BIND, REPORT)
                val report = service.stop()
                process.steps.value shouldBe listOf(BIND, REPORT, "last", "ended", RELEASE)
                process.report shouldBeSameInstanceAs report
                service.process shouldBe null
            }
        }

        test("learns of a fatal failure from the report of the shutdown, also before the service started") {
            withScope { scope ->
                val process = RecordingProcess()
                val service = described(scope) {
                    kaddon { install(processAddon(process)) }
                    failure { classify { fatal<IllegalStateException>() } }
                }
                service.failures.submit(IllegalStateException(BROKEN), FailureOrigin.Job("import"))
                val own = service.host.scope.ownJob
                own.join()
                process.report?.reason.shouldBeInstanceOf<ShutdownReason.FatalError>()
            }
        }

        test("cannot hold up the end of the service when it fails to give the process back") {
            withScope { scope ->
                val logging = RecordingLogging()
                val process = RecordingProcess(releaseFailure = IllegalStateException(SECRET))
                val service = described(scope) {
                    kaddon {
                        install(loggingAddon(logging))
                        install(processAddon(process))
                    }
                }
                service.start().failureOrNull() shouldBe null
                service.host.unload(AddonId(PROCESS_ID)).failureOrNull() shouldBe null
                eventually(20.seconds) {
                    val failed = logging.logger.records.single { record ->
                        record.message == "The tie to the process failed while the service let go of it"
                    }
                    "${failed.fields["cause"]}" shouldBe "\"IllegalStateException\""
                }
                service.stop().isClean shouldBe true
                logging.logger.records.none { record -> "$record".contains(SECRET) } shouldBe true
            }
        }

        test("cannot hide a failed start when it fails while it learns of it") {
            withScope { scope ->
                val logging = RecordingLogging()
                val process = RecordingProcess(unstartedFailure = IllegalStateException(SECRET))
                val failing = createAddon(id = "com.acme.failing") { start { error(BROKEN) } }
                val service = described(scope) {
                    kaddon {
                        install(loggingAddon(logging))
                        install(processAddon(process))
                        install(failing)
                    }
                }
                val outcome = service.run()
                outcome.failureOrNull().shouldBeInstanceOf<StartFailure.AddonFailed>()
                process.steps.value shouldContain "unstarted"
                logging.logger.records.none { record -> "$record".contains(SECRET) } shouldBe true
            }
        }

        test("logs a failure without a name when its class has none") {
            withScope { scope ->
                val logging = RecordingLogging()
                val nameless = object : RuntimeException(SECRET) {}
                val service = described(scope) {
                    kaddon {
                        install(loggingAddon(logging))
                        install(processAddon(RecordingProcess(releaseFailure = nameless)))
                    }
                }
                service.start().failureOrNull() shouldBe null
                service.host.unload(AddonId(PROCESS_ID)).failureOrNull() shouldBe null
                eventually(20.seconds) {
                    val written = logging.logger.records.filter { record -> record.level == LogLevel.Warn }
                    written.map { record -> "${record.fields["cause"]}" } shouldContain "\"\""
                }
                service.stop().isClean shouldBe true
            }
        }

        test("is shown in the log, so that a missing one is noticed") {
            withScope { scope ->
                val tied = RecordingLogging()
                val bound = described(scope) {
                    kaddon {
                        install(loggingAddon(tied))
                        install(processAddon(RecordingProcess()))
                    }
                }
                tied.processField() shouldBe "true"
                val _ = bound.stop()
                val loose = RecordingLogging()
                val unbound = described(scope) { kaddon { install(loggingAddon(loose)) } }
                loose.processField() shouldBe "false"
                unbound.process shouldBe null
                val _ = unbound.stop()
            }
        }

        test("shows the shutdown it is offered") {
            withScope { scope ->
                val process = RecordingProcess()
                val service = described(scope) { kaddon { install(processAddon(process)) } }
                val context = checkNotNull(process.context)
                context.toString() shouldStartWith "ProcessContext(Shutdown("
                val _ = service.stop()
            }
        }
    }

    context("an addon that brings a tie") {
        test("is refused under its id for what it finds when it binds, and leaves nothing behind") {
            withScope { scope ->
                val problems = problemsOf(scope) {
                    named()
                    kaddon { install(processAddon(RecordingProcess(bindFailure = refusal()))) }
                }
                problems.keys shouldBe setOf("addons[\"$PROCESS_ID\"].sinks")
                awaitChildrenOf(scope)
            }
        }

        test("never binds when the rest of the description is refused") {
            withScope { scope ->
                val process = RecordingProcess()
                val _ = problemsOf(scope) { kaddon { install(processAddon(process)) } }
                process.steps.value shouldBe emptyList()
            }
        }

        test("gives the process back when a task of the service takes a name of its own") {
            withScope { scope ->
                val process = RecordingProcess()
                val _ = problemsOf(scope) {
                    named()
                    shutdown { release { task("kortex.orders.failures-close") { action {} } } }
                    kaddon { install(processAddon(process)) }
                }
                process.steps.value.last() shouldBe RELEASE
            }
        }

        test("is refused next to another one and in a host without a service") {
            withScope { scope ->
                val problems = problemsOf(scope) {
                    named()
                    kaddon {
                        install(processAddon(RecordingProcess()))
                        install(processAddon(RecordingProcess(), id = "com.acme.other"))
                    }
                }
                problems.keys shouldBe setOf("addons[\"com.acme.other\"]")
                shouldThrow<ValidationException> { testHost(scope) { install(processAddon(RecordingProcess())) } }
            }
        }
    }

    context("a tie that changes while the host runs") {
        test("is released when it is unloaded and made when it is loaded") {
            withScope { scope ->
                val first = RecordingProcess()
                val service = described(scope) { kaddon { install(processAddon(first)) } }
                service.start().failureOrNull() shouldBe null
                service.host.unload(AddonId(PROCESS_ID)).failureOrNull() shouldBe null
                eventually(20.seconds) { first.steps.value.last() shouldBe RELEASE }
                val second = RecordingProcess()
                service.host.load(processAddon(second)).failureOrNull() shouldBe null
                eventually(20.seconds) { service.process shouldBeSameInstanceAs second }
                val _ = service.stop()
                val own = service.host.scope.ownJob
                own.join()
                first.steps.value shouldBe listOf(BIND, REPORT, RELEASE)
                second.steps.value shouldBe listOf(BIND, REPORT, "ended", RELEASE)
            }
        }

        test("leaves the service untied when the new one cannot bind") {
            withScope { scope ->
                val service = described(scope)
                service.start().failureOrNull() shouldBe null
                val broken = RecordingProcess(bindFailure = IllegalStateException(BROKEN))
                val _ = service.host.load(processAddon(broken))
                service.process shouldBe null
                service.stop().isClean shouldBe true
            }
        }
    }
})
