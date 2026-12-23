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

package com.davils.kortex.network.server.standard

import com.davils.kaddon.core.addon.Addon
import com.davils.kaddon.core.addon.Unconfigured
import com.davils.kaddon.core.addon.UnconfiguredBuilder
import com.davils.kaddon.core.addon.createAddon
import com.davils.kaddon.core.health.HealthStatus
import com.davils.kore.core.validation.report.ValidationException
import com.davils.kortex.fixture.server.UnboundServer
import com.davils.kortex.testing.withTestService
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import com.davils.kollect.core.health.HealthStatus as ProbeStatus

private fun reporting(status: HealthStatus): Addon<UnconfiguredBuilder, Unconfigured, Unit> =
    createAddon(id = "com.acme.reporting") {
        health { status }
        start { }
    }

private suspend fun readinessWith(status: HealthStatus): ProbeStatus = withTestService(configure = {
    kaddon {
        install(UnboundServer)
        install(Health)
        install(reporting(status))
    }
}) { tested ->
    val report = checkNotNull(tested.addon(Health)).readiness()
    val member = report.members.single { found -> found.path == "addons" }
    member.status shouldBe report.status
    report.status
}

class HealthTest : FunSpec({
    context("the readiness of a service") {
        test("holds the worst health its addons report to their host") {
            readinessWith(HealthStatus.Up) shouldBe ProbeStatus.Up
            readinessWith(HealthStatus.Degraded) shouldBe ProbeStatus.Degraded
            readinessWith(HealthStatus.Down) shouldBe ProbeStatus.Down
        }
    }

    context("the probes") {
        test("need the listeners that serve them") {
            shouldThrow<ValidationException> { withTestService(configure = { kaddon { install(Health) } }) { } }
        }
    }
})
