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
import com.davils.kaddon.core.addon.createAddon
import com.davils.kaddon.core.health.HealthStatus
import com.davils.kapi.runtime.server.mount
import com.davils.kollect.core.health.ReasonCode
import com.davils.kortex.core.extension.ServiceExtensions
import com.davils.kortex.core.extension.serviceExtensions
import com.davils.kortex.core.health.HealthIndicators
import com.davils.kortex.core.health.IndicatorContribution
import com.davils.kortex.network.api.system.server.SystemHealthRoutes
import com.davils.kortex.network.server.RouteContribution
import com.davils.kortex.network.server.Routes
import com.davils.kortex.network.server.Server
import com.davils.kortex.network.server.internal.standard.ProbeService
import kotlinx.coroutines.CompletableDeferred
import com.davils.kollect.core.health.Health as IndicatorHealth

private const val ADDONS: String = "addons"

/**
 * The probes of liveness, readiness and startup of a service, as `openapi.yaml` of `kortex-server` documents them:
 * `GET /health/live`, `/health/ready` and `/health/startup`, answered with `application/health+json`, 200 while the
 * probe passes or warns and 503 once it fails.
 *
 * Every addon brings its indicators through [HealthIndicators]. Readiness also holds the indicator `addons`, the worst
 * health the addons of the service report to its host with `health { }`, fails until every addon started and from the
 * moment the shutdown begins. A probe names the indicators only when [HealthBuilder.isDetailed] is on.
 *
 * @since 1.0.0
 */
public val Health: Addon<HealthBuilder, HealthConfiguration, HealthReports> =
    createAddon(id = "com.davils.kortex.health", configuration = ::HealthBuilder) {
        requires(Server)
        val extensions = serviceExtensions()
        val reports = CompletableDeferred<HealthReports>()
        val routes = SystemHealthRoutes(ProbeService(host, reports, configuration.isDetailed))
        extend(Routes, RouteContribution(configuration.exposures) { mount(routes) })
        start {
            val contributed = extensions.get()
            val built = HealthReports(this, contributed.healthIndicators + addonHealthOf(contributed))
            reports.complete(built)
            built
        }
        started { reports.await().markStarted() }
    }

private fun addonHealthOf(extensions: ServiceExtensions): IndicatorContribution = IndicatorContribution(
    name = ADDONS,
    indicator = { healthOf(extensions.hostHealth()) },
)

private fun healthOf(status: HealthStatus): IndicatorHealth = when (status) {
    HealthStatus.Up -> IndicatorHealth.Up
    HealthStatus.Degraded -> IndicatorHealth.degraded(ReasonCode.Reported)
    HealthStatus.Down -> IndicatorHealth.down(ReasonCode.Reported)
}
