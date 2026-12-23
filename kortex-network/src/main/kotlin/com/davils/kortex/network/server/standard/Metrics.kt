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
import com.davils.kapi.runtime.server.mount
import com.davils.kollect.core.MeterRegistry
import com.davils.kortex.network.api.system.server.SystemMetricsRoutes
import com.davils.kortex.network.server.Exposure
import com.davils.kortex.network.server.RouteContribution
import com.davils.kortex.network.server.Routes
import com.davils.kortex.network.server.Server
import com.davils.kortex.network.server.internal.standard.MeterService
import kotlinx.coroutines.CompletableDeferred

/**
 * The meters of a service, as `openapi.yaml` of `kortex-server` documents them: `GET /metrics` answers the meters of
 * the service in the text exposition format of Prometheus, within the limits of kollect.
 *
 * Served only on the mesh and IPC listeners by default, because the meters tell much about a service; a public
 * listener serves them only when [EndpointBuilder.exposures] names it.
 *
 * @since 1.0.0
 */
public val Metrics: Addon<EndpointBuilder, EndpointConfiguration, MeterRegistry> =
    createAddon(
        id = "com.davils.kortex.metrics",
        configuration = { EndpointBuilder(setOf(Exposure.Mesh, Exposure.Ipc)) },
    ) {
        requires(Server)
        val registry = CompletableDeferred<MeterRegistry>()
        val routes = SystemMetricsRoutes(MeterService(registry))
        extend(Routes, RouteContribution(configuration.exposures) { mount(routes) })
        start {
            registry.complete(meters)
            meters
        }
    }
