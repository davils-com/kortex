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

package com.davils.kortex.core.kheck

import com.davils.kheck.api.LogLevel
import com.davils.kheck.api.record.LogValue
import com.davils.kheck.testing.RecordingLogger
import com.davils.konfetti.testing.testEventBus
import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.core.ServiceBuilder
import com.davils.kortex.core.ServiceEvent
import com.davils.kortex.core.StartFailure
import com.davils.kortex.core.configuration.Configured
import com.davils.kortex.core.kheck.fixture.FailingGreeter
import com.davils.kortex.core.kheck.fixture.GREETED
import com.davils.kortex.core.kheck.fixture.Greeted
import com.davils.kortex.core.kheck.fixture.Greeter
import com.davils.kortex.core.plugin.createPlugin
import com.davils.kortex.core.serviceIdentity
import com.davils.kortex.core.tuning.RemotePatch
import com.davils.kortex.core.tuning.TuningSource
import com.davils.kortex.core.tuning.TuningSources
import com.davils.kortex.fixture.configuration.MemoryMaterials
import com.davils.kortex.fixture.configuration.checkRoundTrips
import com.davils.kortex.testing.TestServiceDefaults
import com.davils.kortex.testing.withTestService
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.time.Duration.Companion.milliseconds

private const val STARTED: String = "The service started"
private const val STOPPING: String = "The service is stopping"
private const val POLLS: Int = 200
private const val POLL_MILLIS: Int = 10

private fun scopeOf(dispatcher: CoroutineDispatcher = Dispatchers.Default): CoroutineScope =
    CoroutineScope(SupervisorJob() + dispatcher)

private suspend fun RecordingLogger.awaitMessage(message: String) {
    var polls = 0
    while (message !in messages && polls < POLLS) {
        delay(POLL_MILLIS.milliseconds)
        polls += 1
    }
}

class LoggingTest : FunSpec({
    context("a service with logging") {
        test("logs its start and its shutdown with its identity") {
            val logger = RecordingLogger()
            withTestService(configure = { install(Logging) { this.logger = logger } }) { tested ->
                tested.plugin(Logging)?.name shouldBe logger.name
                logger.awaitMessage(STARTED)
                logger.messages shouldContain STARTED
                val started = logger.events.first { event -> event.message == STARTED }
                started.fields["service"] shouldBe LogValue.Text(TestServiceDefaults.NAME)
                tested.stop()
                logger.awaitMessage(STOPPING)
                logger.messages shouldContain STOPPING
            }
        }

        test("logs the events of the topics other plugins contribute, once per topic") {
            val logger = RecordingLogger()
            val configure: ServiceBuilder.() -> Unit = {
                install(Logging) { this.logger = logger }
                install(Greeter)
            }
            withTestService(configure = configure) {
                logger.awaitMessage(GREETED)
                logger.messages shouldContain GREETED
                logger.levels shouldNotContain LogLevel.Error
            }
            EventLog(Greeted.TOPIC) { }.toString() shouldBe "EventLog(kortex.test.greetings)"
        }

        test("keeps logging when the log of an event fails") {
            val logger = RecordingLogger()
            val configure: ServiceBuilder.() -> Unit = {
                install(Logging) { this.logger = logger }
                install(FailingGreeter)
            }
            withTestService(configure = configure) { tested ->
                logger.awaitMessage(STARTED)
                tested.stop()
                logger.awaitMessage(STOPPING)
                logger.messages shouldContain STOPPING
            }
        }

        test("logs only from the level a source of tuning sends while it runs, for its children too") {
            val logger = RecordingLogger()
            val patches = MutableStateFlow<RemotePatch?>(null)
            val tuning = createPlugin<Unit>(name = "tuning") {
                contribute(TuningSources, TuningSource { _ -> patches })
                start { }
            }
            withTestService(configure = {
                install(tuning)
                install(Logging) {
                    this.logger = logger
                    level = LogLevel.Debug
                }
            }) { tested ->
                val gated = checkNotNull(tested.plugin(Logging))
                gated.isEnabled(LogLevel.Debug) shouldBe true
                gated.isEnabled(LogLevel.Trace) shouldBe false
                val level = JsonPrimitive(LogLevel.Error.name)
                patches.value = RemotePatch(patch = JsonObject(mapOf("level" to level)), source = "test", revision = 1L)
                var polls = 0
                while (gated.isEnabled(LogLevel.Info) && polls < POLLS) {
                    delay(POLL_MILLIS.milliseconds)
                    polls += 1
                }
                gated.child("child").isEnabled(LogLevel.Info) shouldBe false
                gated.isEnabled(LogLevel.Error) shouldBe true
                tested.stop()
                delay(POLL_MILLIS.milliseconds)
                logger.messages shouldNotContain STOPPING
            }
            LoggingModel(LogLevel.Warn).toString() shouldBe "LoggingModel(level=Warn)"
            (LoggingModel() == LoggingModel(LogLevel.Trace)) shouldBe true
            (LoggingModel() == Any()) shouldBe false
            LoggingModel().hashCode() shouldBe LogLevel.Trace.hashCode()
            val sectioned = LoggingSection.prepare(LoggingModel(LogLevel.Warn), MemoryMaterials().materials())
            val configured = sectioned.shouldBeInstanceOf<Outcome.Success<Configured<LoggingBuilder>>>().value
            val builder = LoggingBuilder()
            builder.logger = logger
            configured.applyTo(builder)
            builder.build().level shouldBe LogLevel.Warn
            checkRoundTrips(LoggingModel.serializer(), empty = LoggingModel(), full = LoggingModel(LogLevel.Warn))
        }

        test("needs a logger") {
            val builder = LoggingBuilder()
            builder.logger shouldBe null
            builder.validate().errors.map { violation -> violation.code } shouldBe
                listOf(LoggingConfiguration.MISSING_LOGGER)
            val configuration = LoggingConfiguration(null)
            shouldThrow<IllegalStateException> { configuration.logger }
            configuration.toString() shouldBe "LoggingConfiguration(level=Trace)"
        }
    }

    context("a failed start") {
        test("is logged as an error") {
            val logger = RecordingLogger()
            val service = serviceIdentity {
                name = "orders"
                version = "1.0.0"
            }
            logger.log(ServiceEvent.StartFailed(service, StartFailure.AlreadyStarted))
            logger.levels shouldBe listOf(LogLevel.Error)
        }
    }

    context("a bus without the topic of services") {
        test("gets the topic declared") {
            val scope = scopeOf()
            try {
                val bus = testEventBus(scope)
                bus.logServiceEvents(logger = RecordingLogger(), owner = scope)
                (ServiceEvent.TOPIC in bus) shouldBe true
                val second = bus.logServiceEvents(logger = RecordingLogger(), name = "second")
                second.getOrThrow().detach()
            } finally {
                scope.cancel()
            }
        }
    }
})
