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

package com.davils.kortex.network.server.internal.standard

import com.davils.kaddon.core.addon.AddonContext
import com.davils.kaddon.core.addon.createAddon
import com.davils.kollect.core.MeterRegistry
import com.davils.kollect.core.health.Health
import com.davils.kollect.core.health.HealthIndicator
import com.davils.kollect.core.health.Impact
import com.davils.kollect.core.health.ReasonCode
import com.davils.kollect.core.meterRegistry
import com.davils.kollect.exposition.exposition
import com.davils.kollect.exposition.expositionLimits
import com.davils.kortex.core.health.IndicatorContribution
import com.davils.kortex.core.health.Probe
import com.davils.kortex.network.api.system.model.SystemStatus
import com.davils.kortex.network.api.system.operation.SystemLiveResponse
import com.davils.kortex.network.api.system.operation.SystemMetricsResponse
import com.davils.kortex.network.api.system.operation.SystemReadyResponse
import com.davils.kortex.network.api.system.operation.SystemStartupResponse
import com.davils.kortex.network.server.standard.HealthReports
import com.davils.kortex.testing.withTestService
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.CompletableDeferred

private val down: HealthIndicator = HealthIndicator { Health.down(ReasonCode.Reported) }
private val degraded: HealthIndicator = HealthIndicator { Health.degraded(ReasonCode.Reported) }

private val Capturing = createAddon<AddonContext>(id = "com.acme.capturing") { start { this } }

private suspend fun <R> withContext(block: suspend (AddonContext) -> R): R =
    withTestService(configure = { kaddon { install(Capturing) } }) { tested ->
        block(
            checkNotNull(tested.addon(Capturing)),
        )
    }

class StandardServicesTest : FunSpec({
    context("the probes") {
        test("fail readiness until every addon started, and pass it afterwards") {
            withContext { context ->
                val reports = HealthReports(context, emptyList())
                val service = ProbeService(context.host, CompletableDeferred(reports), isDetailed = false)
                service.ready().shouldBeInstanceOf<SystemReadyResponse.ServiceUnavailable>()
                reports.toString() shouldBe "HealthReports(started=false)"
                reports.markStarted()
                service.ready().shouldBeInstanceOf<SystemReadyResponse.Ok>()
            }
        }

        test("fail liveness and startup with a failing indicator and warn with a degrading one") {
            withContext { context ->
                val contributions = listOf(
                    IndicatorContribution(name = "heart", indicator = down, probe = Probe.Liveness),
                    IndicatorContribution(name = "boot", indicator = down, probe = Probe.Startup),
                    IndicatorContribution(
                        name = "cache",
                        indicator = degraded,
                        probe = Probe.Readiness,
                        impact = Impact.Degrading,
                    ),
                )
                val reports = HealthReports(context, contributions)
                reports.markStarted()
                val service = ProbeService(context.host, CompletableDeferred(reports), isDetailed = true)
                service.live().shouldBeInstanceOf<SystemLiveResponse.ServiceUnavailable>()
                service.startup().shouldBeInstanceOf<SystemStartupResponse.ServiceUnavailable>()
                val ready = service.ready().shouldBeInstanceOf<SystemReadyResponse.Ok>()
                ready.body.status shouldBe SystemStatus.WARN
                checkNotNull(ready.body.checks).keys.contains("cache") shouldBe true
            }
        }
    }

    context("the meters") {
        test("are refused with 503 when they exceed the limits of the exposition") {
            val registry: MeterRegistry = meterRegistry()
            registry.counter("kortex_test_requests")
            val tight = exposition { limits = expositionLimits { maximumBytes = 1 } }
            val service = MeterService(CompletableDeferred(registry), tight)
            val refused = service.metrics().shouldBeInstanceOf<SystemMetricsResponse.ServiceUnavailable>()
            refused.content.size shouldBe "The meters exceed the limit maximumBytes".length
        }

        test("are written in the text format of Prometheus") {
            val registry: MeterRegistry = meterRegistry()
            registry.counter("kortex_test_requests")
            val service = MeterService(CompletableDeferred(registry))
            service.metrics().shouldBeInstanceOf<SystemMetricsResponse.Ok>()
        }
    }
})
