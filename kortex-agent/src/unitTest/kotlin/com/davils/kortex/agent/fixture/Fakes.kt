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

package com.davils.kortex.agent.fixture

import com.davils.kapi.runtime.client.ApiClient
import com.davils.kapi.runtime.client.apiClient
import com.davils.kapi.runtime.core.destination.destinationPolicy
import com.davils.kapi.runtime.server.Kapi
import com.davils.kapi.runtime.server.mount
import com.davils.kortex.controlplane.api.model.ControlPlaneAccessPolicy
import com.davils.kortex.controlplane.api.model.ControlPlaneEndpoint
import com.davils.kortex.controlplane.api.model.ControlPlaneEndpointSlice
import com.davils.kortex.controlplane.api.model.ControlPlaneMeshEndpoint
import com.davils.kortex.controlplane.api.model.ControlPlaneMetadata
import com.davils.kortex.controlplane.api.server.ControlPlaneAccessRoutes
import com.davils.kortex.controlplane.api.server.ControlPlaneAccessService
import com.davils.kortex.controlplane.api.server.ControlPlaneCoordinationRoutes
import com.davils.kortex.controlplane.api.server.ControlPlaneCoordinationService
import com.davils.kortex.controlplane.api.server.ControlPlaneEndpointsRoutes
import com.davils.kortex.controlplane.api.server.ControlPlaneEndpointsService
import com.davils.kortex.controlplane.api.server.ControlPlaneInstancesRoutes
import com.davils.kortex.controlplane.api.server.ControlPlaneInstancesService
import io.ktor.server.application.install
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication

internal const val LOCALHOST: String = "localhost"
internal const val MESH_PORT: Int = 8444

internal fun sliceOf(service: String, vararg instances: String): ControlPlaneEndpointSlice = ControlPlaneEndpointSlice(
    metadata = ControlPlaneMetadata(name = service),
    endpoints = instances.map { instance ->
        ControlPlaneEndpoint(instance = instance, mesh = ControlPlaneMeshEndpoint(host = instance, port = MESH_PORT))
    },
)

internal fun policyOf(target: String, source: String, operations: List<String>? = null): ControlPlaneAccessPolicy =
    ControlPlaneAccessPolicy(
        metadata = ControlPlaneMetadata(name = "$source-to-$target"),
        target = target,
        sources = listOf(source),
        operations = operations,
    )

internal fun withFakes(
    instances: ControlPlaneInstancesService = FakeInstances(),
    endpoints: ControlPlaneEndpointsService = FakeEndpoints(slices = emptyList(), changes = emptyList()),
    access: ControlPlaneAccessService = FakeAccess(policies = emptyList(), changes = emptyList()),
    coordination: ControlPlaneCoordinationService = FakeCoordination(),
    block: suspend (ApiClient) -> Unit,
) {
    testApplication {
        application {
            install(Kapi)
            routing {
                mount(ControlPlaneInstancesRoutes(instances))
                mount(ControlPlaneEndpointsRoutes(endpoints))
                mount(ControlPlaneAccessRoutes(access))
                mount(ControlPlaneCoordinationRoutes(coordination))
            }
        }
        val http = createClient { followRedirects = false }
        val api = apiClient(http) {
            baseUrl = "http://$LOCALHOST"
            destinations = destinationPolicy {
                schemes = setOf("http")
                hosts = setOf(LOCALHOST)
            }
            isDefaultResilience = false
            isDefaultProtection = false
        }
        block(api)
    }
}
