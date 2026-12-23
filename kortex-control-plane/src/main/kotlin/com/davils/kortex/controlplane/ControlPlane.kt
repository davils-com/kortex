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

@file:OptIn(DavilsInternal::class)

package com.davils.kortex.controlplane

import com.davils.kaddon.core.addon.Addon
import com.davils.kaddon.core.addon.createAddon
import com.davils.kapi.runtime.server.mount
import com.davils.kollect.core.health.Health
import com.davils.kollect.core.health.HealthIndicator
import com.davils.kollect.core.health.Impact
import com.davils.konfetti.core.EventBus
import com.davils.konfetti.core.publish.Emitter
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.controlplane.etcd.Etcd
import com.davils.kortex.controlplane.internal.api.AccessApi
import com.davils.kortex.controlplane.internal.api.ConfigsApi
import com.davils.kortex.controlplane.internal.api.CoordinationApi
import com.davils.kortex.controlplane.internal.api.EndpointsApi
import com.davils.kortex.controlplane.internal.api.FederationApi
import com.davils.kortex.controlplane.internal.api.FlagsApi
import com.davils.kortex.controlplane.internal.api.FleetsApi
import com.davils.kortex.controlplane.internal.api.InstancesApi
import com.davils.kortex.controlplane.internal.api.Parts
import com.davils.kortex.controlplane.internal.api.Placing
import com.davils.kortex.controlplane.internal.api.RolloutsApi
import com.davils.kortex.controlplane.internal.cache.healthOf
import com.davils.kortex.controlplane.internal.cache.observe
import com.davils.kortex.controlplane.internal.controller.ControllerCaches
import com.davils.kortex.controlplane.internal.controller.ControllerHooks
import com.davils.kortex.controlplane.internal.controller.EndpointController
import com.davils.kortex.controlplane.internal.controller.Leadership
import com.davils.kortex.controlplane.internal.coordination.LocalCoordination
import com.davils.kortex.controlplane.internal.federation.BundleCheck
import com.davils.kortex.controlplane.internal.federation.FederationController
import com.davils.kortex.controlplane.internal.federation.federationOf
import com.davils.kortex.controlplane.internal.federation.leaderWork
import com.davils.kortex.controlplane.internal.fleet.FleetController
import com.davils.kortex.controlplane.internal.fleet.observeFleets
import com.davils.kortex.controlplane.internal.log
import com.davils.kortex.controlplane.internal.rollout.RolloutJudge
import com.davils.kortex.controlplane.internal.rollout.observeRollouts
import com.davils.kortex.controlplane.internal.staged.StagedController
import com.davils.kortex.core.coordination.Coordination
import com.davils.kortex.core.coordination.Coordinations
import com.davils.kortex.core.coordination.DeferredCoordination
import com.davils.kortex.core.health.HealthIndicators
import com.davils.kortex.core.health.IndicatorContribution
import com.davils.kortex.core.logging.EventLog
import com.davils.kortex.core.logging.EventLogs
import com.davils.kortex.network.api.controlplane.model.ControlPlaneOrigin
import com.davils.kortex.network.api.controlplane.server.ControlPlaneAccessRoutes
import com.davils.kortex.network.api.controlplane.server.ControlPlaneConfigsRoutes
import com.davils.kortex.network.api.controlplane.server.ControlPlaneCoordinationRoutes
import com.davils.kortex.network.api.controlplane.server.ControlPlaneEndpointsRoutes
import com.davils.kortex.network.api.controlplane.server.ControlPlaneFederationRoutes
import com.davils.kortex.network.api.controlplane.server.ControlPlaneFlagsRoutes
import com.davils.kortex.network.api.controlplane.server.ControlPlaneFleetsRoutes
import com.davils.kortex.network.api.controlplane.server.ControlPlaneInstancesRoutes
import com.davils.kortex.network.api.controlplane.server.ControlPlaneRolloutsRoutes
import com.davils.kortex.network.client.Clients
import com.davils.kortex.network.server.Exposure
import com.davils.kortex.network.server.RouteContribution
import com.davils.kortex.network.server.Routes
import com.davils.kortex.network.server.Server
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch

private const val CACHE_INDICATOR: String = "control_plane_cache"
private const val FEDERATION_INDICATOR: String = "federation"

/**
 * The control plane of a mesh in the manner of Kubernetes: the registry of the instances of its services, the
 * endpoints of every service, and the roles, role bindings and access policies that say who may do what, kept in
 * etcd through the addon [Etcd], which every instance of the control plane shares and without which no mesh runs.
 *
 * The instance is [Registry]. The API of `control-plane.yaml` is served on the mesh listener only, for the SPIFFE id
 * of every caller: an instance is written, renewed and removed only by the service it names or by a role binding;
 * every service of the trust domain reads the endpoints and the access policies; every other operation needs a role
 * binding or an admin, so that the control plane denies by default. An instance lives under a lease of etcd as long
 * as it sends heartbeats. One instance of the control plane holds a mutex of etcd under the lease of its session to
 * run the endpoint controller, which keeps one endpoint slice of the ready instances per service, fences every write
 * by the revision of that mutex, acts on every change of the instances and stops the moment its session ends.
 *
 * The control plane watches over the instances and starts none: a fleet says how many instances of a service are
 * wanted and how many it needs at least, and the leading instance writes what it sees and the condition that follows
 * into its status, publishes [ControlPlaneEvent.FleetTransitioned] and shows it in the meters
 * `kortex.controlplane.fleet.instances` and `kortex.controlplane.fleet.condition`, for the platform to act on. An
 * instance ordered to drain learns of it with its next heartbeat and stops in an orderly way; an order that would
 * leave fewer ready instances than the fleet needs is refused, also when two are given at once.
 *
 * @since 1.0.0
 */
public val ControlPlane: Addon<ControlPlaneBuilder, ControlPlaneConfiguration, Registry> =
    createAddon(id = "com.davils.kortex.controlplane", configuration = ::ControlPlaneBuilder) {
        val settings = configuration
        val etcd = requires(Etcd)
        requires(Server)
        val clients = optional(Clients)
        val held = Leadership()
        val started = CompletableDeferred<Parts>()
        val parts: suspend () -> Parts = { started.await() }
        val coordination = CompletableDeferred<Coordination>()
        extend(Coordinations, DeferredCoordination(coordination))
        val cached = HealthIndicator { healthOf(started.await().caches) }
        extend(HealthIndicators, IndicatorContribution(name = CACHE_INDICATOR, indicator = cached))
        val federating = CompletableDeferred<FederationController?>()
        val federated = HealthIndicator { federating.await()?.health() ?: Health.Up }
        extend(
            HealthIndicators,
            IndicatorContribution(name = FEDERATION_INDICATOR, indicator = federated, impact = Impact.Degrading),
        )
        extend(EventLogs, EventLog(ControlPlaneEvent.TOPIC) { event -> log(event) })
        extend(
            Routes,
            RouteContribution(setOf(Exposure.Mesh)) {
                mount(ControlPlaneInstancesRoutes(InstancesApi(parts)))
                mount(ControlPlaneEndpointsRoutes(EndpointsApi(parts)))
                mount(ControlPlaneAccessRoutes(AccessApi(parts)))
                mount(ControlPlaneCoordinationRoutes(CoordinationApi(parts)))
                mount(ControlPlaneFleetsRoutes(FleetsApi(parts)))
                mount(ControlPlaneRolloutsRoutes(RolloutsApi(parts)))
                mount(ControlPlaneConfigsRoutes(ConfigsApi(parts)))
                mount(ControlPlaneFlagsRoutes(FlagsApi(parts)))
                mount(ControlPlaneFederationRoutes(FederationApi(parts)))
            },
        )
        start {
            val built = Parts(
                client = etcd.get(),
                trustDomain = settings.trustDomainOrThrow(),
                admins = settings.admins,
                instanceTtl = settings.instanceTtl,
                locality = Placing(cell = settings.cell, region = settings.region, zones = settings.zones),
                federation = settings.crypto?.let { crypto ->
                    BundleCheck(crypto = crypto, roots = settings.federationRoots, own = settings.trustDomainOrThrow())
                },
                timeSource = timeSource,
                report = reportOf(events),
            )
            built.caches.forEach { cache -> scope.launch(dispatcher) { cache.run() } }
            meters.observe(built.caches)
            meters.observeFleets(built.fleetCache)
            meters.observeRollouts(built.rolloutCache)
            started.complete(built)
            val service = host.name
            coordination.complete(LocalCoordination(built.coordinator, service = service, timeSource = timeSource))
            Registry(configuration = settings, parts = built, leadership = held)
        }
        started {
            val built = started.await()
            val report = reportOf(events)
            val federation = federationOf(parts = built, clients = clients.get(), clock = clock)
            federating.complete(federation)
            val controller = EndpointController(
                client = built.client,
                instances = built.instances,
                slices = built.endpointSlices,
                leadership = settings.leadership,
                origin = ControlPlaneOrigin(cell = settings.cell, region = settings.region),
                clock = clock,
                held = held,
                caches = ControllerCaches(
                    instances = built.instanceCache,
                    slices = built.sliceCache,
                    rollouts = built.rolloutCache,
                ),
                hooks = ControllerHooks(
                    judge = leaderWork(
                        judge = RolloutJudge(
                            rollouts = built.rollouts,
                            rolloutCache = built.rolloutCache,
                            instanceCache = built.instanceCache,
                            signals = built.signals,
                            clock = clock,
                            report = report,
                        ),
                        staged = StagedController(parts = built, clock = clock),
                        fleets = FleetController(parts = built, clock = clock),
                        federation = federation,
                    ),
                    report = report,
                ),
            )
            scope.launch(dispatcher) { controller.run() }
        }
    }

private fun reportOf(events: EventBus): (ControlPlaneEvent) -> Unit {
    val emitter = Emitter(events, ControlPlaneEvent.TOPIC)
    return { event -> emitter.send(event) }
}
