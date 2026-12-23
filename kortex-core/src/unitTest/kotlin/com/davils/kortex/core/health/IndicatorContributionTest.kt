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

package com.davils.kortex.core.health

import com.davils.kollect.core.health.Health
import com.davils.kollect.core.health.HealthIndicator
import com.davils.kollect.core.health.Impact
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val DATABASE: String = "database"
private const val LONGEST: Int = 63

private val healthy: HealthIndicator = HealthIndicator { Health.Up }

private fun named(name: String): IndicatorContribution = IndicatorContribution(name = name, indicator = healthy)

class IndicatorContributionTest : FunSpec({
    context("an indicator an addon brings") {
        test("counts towards readiness and is critical by default") {
            val contribution = named(DATABASE)
            contribution.probe shouldBe Probe.Readiness
            contribution.impact shouldBe Impact.Critical
            contribution.timeout shouldBe 5.seconds
            contribution.indicator.check() shouldBe Health.Up
            contribution.toString() shouldBe "IndicatorContribution(database, Readiness, Critical)"
        }

        test("counts towards the probe it names") {
            Probe.entries.forEach { probe ->
                val contribution = IndicatorContribution(name = DATABASE, indicator = healthy, probe = probe)
                contribution.probe shouldBe probe
            }
        }

        test("needs a name of its kind, up to the limit") {
            named("a".repeat(LONGEST)).name.length shouldBe LONGEST
            listOf("", " ", "with-dash", "Database", "1st", "a".repeat(LONGEST + 1)).forEach { name ->
                shouldThrow<IllegalArgumentException> { named(name) }
            }
        }

        test("needs a positive timeout") {
            shouldThrow<IllegalArgumentException> {
                IndicatorContribution(name = DATABASE, indicator = healthy, timeout = Duration.ZERO)
            }
        }
    }
})
