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

package com.davils.kortex.core.extension

import com.davils.kaddon.core.addon.createAddon
import com.davils.kaddon.core.health.HealthStatus
import com.davils.kollect.core.health.Health
import com.davils.kollect.core.health.HealthIndicator
import com.davils.kortex.core.coordination.Coordinations
import com.davils.kortex.core.coordination.fixture.Recording
import com.davils.kortex.core.health.HealthIndicators
import com.davils.kortex.core.health.IndicatorContribution
import com.davils.kortex.testing.withTestService
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

private val Reader = createAddon<ServiceExtensions>(id = "com.acme.reader") {
    val extensions = serviceExtensions()
    start { extensions.get() }
}

private val Database = createAddon<Unit>(id = "com.acme.database") {
    extend(Coordinations, Recording)
    extend(HealthIndicators, IndicatorContribution(name = "database", indicator = HealthIndicator { Health.Up }))
    health { HealthStatus.Degraded }
    start { }
}

class ServiceExtensionsTest : FunSpec({
    context("the extensions of a service") {
        test("are empty for a service whose addons bring nothing") {
            withTestService(configure = { kaddon { install(Reader) } }) { tested ->
                val found = checkNotNull(tested.addon(Reader))
                found.healthIndicators shouldBe emptyList()
                found.coordination shouldBe null
                found.hostHealth() shouldBe HealthStatus.Up
                found.toString() shouldBe "ServiceExtensions(healthIndicators=0, eventLogs=0, tuningSources=0, " +
                    "flagSources=0, isCoordinated=false)"
            }
        }

        test("hold what the addons bring and tell the worst health of the host") {
            withTestService(
                configure = {
                    kaddon {
                        install(Database)
                        install(Reader)
                    }
                },
            ) { tested ->
                val found = checkNotNull(tested.addon(Reader))
                found.healthIndicators.map { indicator -> indicator.name } shouldBe listOf("database")
                found.hostHealth() shouldBe HealthStatus.Degraded
                found.coordination shouldBe Recording
                found.toString() shouldContain "isCoordinated=true"
            }
        }
    }
})
