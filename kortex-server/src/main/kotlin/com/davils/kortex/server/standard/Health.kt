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

package com.davils.kortex.server.standard

import com.davils.kapi.runtime.server.mount
import com.davils.kortex.core.health.HealthIndicators
import com.davils.kortex.core.plugin.Plugin
import com.davils.kortex.core.plugin.createPlugin
import com.davils.kortex.server.RouteContribution
import com.davils.kortex.server.Routes
import com.davils.kortex.server.internal.standard.ProbeService
import com.davils.kortex.server.system.server.SystemHealthRoutes
import kotlinx.coroutines.CompletableDeferred

/**
 * The probes of liveness, readiness and startup of a service, as `openapi.yaml` of `kortex-server` documents them:
 * `GET /health/live`, `/health/ready` and `/health/startup`, answered with `application/health+json`, 200 while the
 * probe passes or warns and 503 once it fails.
 *
 * Every plugin contributes its indicators under [HealthIndicators]. Readiness also fails until every plugin started
 * and from the moment the shutdown begins. A probe names the indicators only when [HealthBuilder.isDetailed] is on.
 *
 * @since 1.0.0
 */
public val Health: Plugin<HealthBuilder, HealthConfiguration, HealthReports> =
    createPlugin(name = "health", configuration = ::HealthBuilder) {
        val indicators = collect(HealthIndicators)
        val reports = CompletableDeferred<HealthReports>()
        val routes = SystemHealthRoutes(ProbeService(identity, reports, configuration.isDetailed))
        contribute(Routes, RouteContribution(configuration.exposures) { mount(routes) })
        start {
            val built = HealthReports(this, indicators.all())
            reports.complete(built)
            built
        }
        started { reports.await().markStarted() }
    }
