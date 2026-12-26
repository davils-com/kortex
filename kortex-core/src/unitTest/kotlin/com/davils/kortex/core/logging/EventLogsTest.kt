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

import com.davils.kaddon.core.HostEvent
import com.davils.kaddon.core.addon.Addon
import com.davils.kaddon.core.addon.Unconfigured
import com.davils.kaddon.core.addon.UnconfiguredBuilder
import com.davils.kaddon.core.addon.createAddon
import com.davils.kheck.core.sink.custom.sink
import com.davils.kheck.testing.CapturingSink
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.validation.report.ValidationException
import com.davils.kore.kheck.LogLevel
import com.davils.kore.kheck.info
import com.davils.kortex.core.ServiceBuilder
import com.davils.kortex.core.configuration.Configured
import com.davils.kortex.core.logging.fixture.FailingGreeter
import com.davils.kortex.core.logging.fixture.GREETED
import com.davils.kortex.core.logging.fixture.Greeted
import com.davils.kortex.core.logging.fixture.Greeter
import com.davils.kortex.core.logging.fixture.SecondGreeter
import com.davils.kortex.core.tuning.RemotePatch
import com.davils.kortex.core.tuning.TuningSource
import com.davils.kortex.core.tuning.TuningSources
import com.davils.kortex.fixture.configuration.MemoryMaterials
import com.davils.kortex.fixture.configuration.checkRoundTrips
import com.davils.kortex.testing.withTestService
import io.kotest.assertions.nondeterministic.eventually
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.time.Duration.Companion.seconds

private const val MEMORY: String = "memory"
private const val NOTICED: String = "An event of the host was noticed"
private const val REFUSED: String = "A section refused a patch and keeps its last valid value"
private const val STOPPED: String = "The host stopped"

private val patience = 5.seconds

private fun logging(sink: CapturingSink, vararg addons: Addon<*, *, *>): ServiceBuilder.() -> Unit = {
    kaddon {
        install(Logging) { kheck { sink(MEMORY, sink) } }
        addons.forEach { addon -> install(addon) }
    }
}

private fun tuning(patches: MutableStateFlow<RemotePatch?>): Addon<UnconfiguredBuilder, Unconfigured, Unit> =
    createAddon(id = "com.acme.tuning") {
        extend(TuningSources, TuningSource { _ -> patches })
        start { }
    }

class EventLogsTest : FunSpec({
    context("the events of the addons") {
        test("become records of the logging") {
            val sink = CapturingSink()
            withTestService(configure = logging(sink, Greeter)) {
                eventually(patience) { sink.messages shouldContain GREETED }
            }
            EventLog(Greeted.TOPIC) { }.toString() shouldBe "EventLog(kortex.test.greetings)"
        }

        test("are read from the topic of the host, which the bus already holds") {
            val sink = CapturingSink()
            val noticing = createAddon(id = "com.acme.noticing") {
                extend(EventLogs, EventLog(HostEvent.TOPIC) { info { NOTICED } })
                start { }
            }
            withTestService(configure = logging(sink, noticing)) {
                eventually(patience) { sink.messages shouldContain NOTICED }
            }
        }

        test("are described once per topic, so that no event is logged twice") {
            shouldThrow<ValidationException> {
                withTestService(configure = logging(CapturingSink(), Greeter, SecondGreeter)) { }
            }
        }

        test("never end the logging when the log of an event fails") {
            val sink = CapturingSink()
            withTestService(configure = logging(sink, FailingGreeter)) { tested -> tested.stop() }
            sink.messages shouldContain STOPPED
            sink.messages shouldNotContain GREETED
        }
    }

    context("the level of the logging") {
        test("follows a source of tuning while the service runs, for every logger") {
            val sink = CapturingSink()
            val patches = MutableStateFlow<RemotePatch?>(null)
            withTestService(configure = logging(sink, tuning(patches))) { tested ->
                tested.logger.isEnabled(LogLevel.Info) shouldBe true
                val level = JsonPrimitive(LogLevel.Error.name)
                patches.value = RemotePatch(patch = JsonObject(mapOf("level" to level)), source = "test", revision = 1L)
                eventually(patience) { tested.logger.isEnabled(LogLevel.Info) shouldBe false }
                tested.logger.child("child").isEnabled(LogLevel.Info) shouldBe false
                tested.logger.isEnabled(LogLevel.Error) shouldBe true
            }
            sink.messages shouldNotContain STOPPED
        }

        test("stays when a patch is refused, which the logging says") {
            val sink = CapturingSink()
            val patches = MutableStateFlow<RemotePatch?>(null)
            withTestService(configure = logging(sink, tuning(patches))) { tested ->
                val level = JsonPrimitive(MEMORY)
                patches.value = RemotePatch(patch = JsonObject(mapOf("level" to level)), source = "test", revision = 1L)
                eventually(patience) { sink.messages shouldContain REFUSED }
                tested.logger.isEnabled(LogLevel.Info) shouldBe true
            }
        }

        test("is read from the section of the configuration") {
            val prepared = LoggingSection.prepare(LoggingModel(LogLevel.Warn), MemoryMaterials().materials())
            val configured = prepared.shouldBeInstanceOf<Outcome.Success<Configured<LoggingBuilder>>>()
            val builder = LoggingBuilder()
            configured.value.applyTo(builder)
            builder.build().level shouldBe LogLevel.Warn
        }

        test("is a model that keeps its value over a round trip") {
            LoggingModel(LogLevel.Warn).toString() shouldBe "LoggingModel(level=Warn)"
            LoggingModel() shouldBe LoggingModel(LogLevel.Trace)
            LoggingModel() shouldNotBe Any()
            checkRoundTrips(LoggingModel.serializer(), empty = LoggingModel(), full = LoggingModel(LogLevel.Warn))
            LoggingModel().hashCode() shouldBe LogLevel.Trace.hashCode()
            checkRoundTrips(LoggingModel.serializer(), empty = LoggingModel(), full = LoggingModel(LogLevel.Warn))
        }
    }
})
