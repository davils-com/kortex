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

package com.davils.kortex.controlplane

import com.davils.kapi.runtime.server.mount
import com.davils.kortex.controlplane.api.server.ControlPlaneAccessRoutes
import com.davils.kortex.controlplane.api.server.ControlPlaneEndpointsRoutes
import com.davils.kortex.controlplane.api.server.ControlPlaneInstancesRoutes
import com.davils.kortex.controlplane.internal.api.AccessApi
import com.davils.kortex.controlplane.internal.api.EndpointsApi
import com.davils.kortex.controlplane.internal.api.InstancesApi
import com.davils.kortex.controlplane.internal.api.Parts
import com.davils.kortex.controlplane.internal.controller.EndpointController
import com.davils.kortex.core.plugin.Plugin
import com.davils.kortex.core.plugin.createPlugin
import com.davils.kortex.server.Exposure
import com.davils.kortex.server.RouteContribution
import com.davils.kortex.server.Routes
import com.davils.kortex.store.Store
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.io.bytestring.encodeToByteString

/**
 * The control plane of a mesh in the manner of Kubernetes: the registry of the instances of its services, the
 * endpoints of every service, and the roles, role bindings and access policies that say who may do what, kept in the
 * plugin [Store] of the service, which a control plane of several instances replicates.
 *
 * The instance is [Registry]. The API of `control-plane.yaml` is served on the mesh listener only, for the SPIFFE id
 * of every caller: an instance is written, renewed and removed only by the service it names or by a role binding;
 * every service of the trust domain reads the endpoints and the access policies; every other operation needs a role
 * binding or an admin, so that the control plane denies by default. An instance lives under a lease of the store as
 * long as it sends heartbeats. One instance of the control plane is elected through a lease of the store to run the
 * endpoint controller, which keeps one endpoint slice of the ready instances per service, fenced by the key of its
 * leadership, and acts on every change of the instances.
 *
 * @since 1.0.0
 */
public val ControlPlane: Plugin<ControlPlaneBuilder, ControlPlaneConfiguration, Registry> =
    createPlugin(name = "control-plane", configuration = ::ControlPlaneBuilder) {
        val settings = configuration
        val store = requires(Store)
        val started = CompletableDeferred<Parts>()
        val parts: suspend () -> Parts = { started.await() }
        contribute(
            Routes,
            RouteContribution(setOf(Exposure.Mesh)) {
                mount(ControlPlaneInstancesRoutes(InstancesApi(parts)))
                mount(ControlPlaneEndpointsRoutes(EndpointsApi(parts)))
                mount(ControlPlaneAccessRoutes(AccessApi(parts)))
            },
        )
        start {
            val built = Parts(
                client = store.get().client,
                trustDomain = settings.trustDomainOrThrow(),
                admins = settings.admins,
                instanceTtl = settings.instanceTtl,
            )
            val controller = EndpointController(
                client = built.client,
                instances = built.instances,
                slices = built.endpointSlices,
                leadership = settings.leadership,
                member = identity.instance.toString().encodeToByteString(),
            )
            scope.launch(dispatcher) { controller.run() }
            started.complete(built)
            Registry(configuration = settings, parts = built)
        }
    }
