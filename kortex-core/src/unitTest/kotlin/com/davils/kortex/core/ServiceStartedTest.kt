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

import com.davils.kollect.core.health.Health
import com.davils.kollect.core.health.HealthIndicator
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kortex.core.fixture.testService
import com.davils.kortex.core.fixture.withScope
import com.davils.kortex.core.health.IndicatorContribution
import com.davils.kortex.core.health.Probe
import com.davils.kortex.core.plugin.createPlugin
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlin.time.Duration

private const val FIRST: String = "first"
private const val SECOND: String = "second"

private val healthy: HealthIndicator = HealthIndicator { Health.Up }

private fun recording(name: String, log: MutableStateFlow<List<String>>) = createPlugin<String>(name = name) {
    start {
        log.update { entries -> entries + "start $name" }
        name
    }
    started { log.update { entries -> entries + "started $name" } }
}

class ServiceStartedTest : FunSpec({
    context("the work after the start") {
        test("runs once every plugin started, in the order they started") {
            withScope { scope ->
                val log = MutableStateFlow(emptyList<String>())
                val described = testService(scope) {
                    install(recording(FIRST, log))
                    install(recording(SECOND, log))
                }
                described.start() shouldBe Outcome.Success(Unit)
                log.value shouldBe listOf("start first", "start second", "started first", "started second")
                described.stop()
            }
        }

        test("stops every plugin again when it fails") {
            withScope { scope ->
                val failing = createPlugin<String>(name = "late-failure") {
                    start { FIRST }
                    started { error("cannot listen") }
                }
                val described = testService(scope) { install(failing) }
                val outcome = described.start()
                val failure = outcome.failureOrNull().shouldBeInstanceOf<StartFailure.PluginFailed>()
                failure.plugin shouldBe "late-failure"
                described.state.value shouldBe ServiceState.Failed
                described.plugin(failing) shouldBe null
                described.stop()
            }
        }
    }

    context("a health indicator") {
        test("counts towards readiness and is critical by default") {
            val contribution = IndicatorContribution(name = "database", indicator = healthy)
            contribution.probe shouldBe Probe.Readiness
            contribution.toString() shouldBe "IndicatorContribution(database, Readiness, Critical)"
        }

        test("needs a name and a positive timeout") {
            shouldThrow<IllegalArgumentException> { IndicatorContribution(name = " ", indicator = healthy) }
            shouldThrow<IllegalArgumentException> { IndicatorContribution(name = "with-dash", indicator = healthy) }
            shouldThrow<IllegalArgumentException> {
                IndicatorContribution(name = "database", indicator = healthy, timeout = Duration.ZERO)
            }
        }
    }
})
