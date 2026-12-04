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

package com.davils.kortex.agent

import com.davils.kollect.core.health.Health
import com.davils.kollect.core.health.HealthIndicator
import com.davils.kollect.core.health.Impact
import com.davils.kollect.core.health.ReasonCode
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.agent.internal.Access
import com.davils.kortex.agent.internal.Assembly
import com.davils.kortex.agent.internal.MeshCoordination
import com.davils.kortex.agent.internal.agentOf
import com.davils.kortex.agent.internal.log
import com.davils.kortex.client.Clients
import com.davils.kortex.controlplane.api.client.ControlPlaneCoordinationClient
import com.davils.kortex.core.coordination.Coordination
import com.davils.kortex.core.coordination.Coordinations
import com.davils.kortex.core.coordination.DeferredCoordination
import com.davils.kortex.core.flags.FlagSource
import com.davils.kortex.core.flags.FlagSources
import com.davils.kortex.core.health.HealthIndicators
import com.davils.kortex.core.health.IndicatorContribution
import com.davils.kortex.core.kheck.EventLog
import com.davils.kortex.core.kheck.EventLogs
import com.davils.kortex.core.plugin.Plugin
import com.davils.kortex.core.plugin.createPlugin
import com.davils.kortex.core.tuning.TuningSource
import com.davils.kortex.core.tuning.TuningSources
import com.davils.kortex.server.MeshAuthorizers
import com.davils.kortex.server.OperationGuards
import com.davils.kortex.server.Server
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import com.davils.kortex.server.standard.Health as HealthPlugin

private const val INDICATOR: String = "mesh_agent"
private const val CERTIFICATE_INDICATOR: String = "mesh_certificate"
private const val CONTROL_PLANE_INDICATOR: String = "mesh_control_plane"
private const val WITHDRAW_TASK: String = "agent.withdraw"
private const val STOP_TASK: String = "agent.stop"

private val unsynced: Health = Health.down(ReasonCode.Reported)

/**
 * The agent of a service on the mesh, which runs in every instance like a kubelet:
 *
 * - it registers the instance with the control plane under its instance id, with the mesh listener at
 *   [AgentConfiguration.host] and, with a [AgentConfiguration.hostId], its IPC listener; it sends a heartbeat every
 *   [AgentConfiguration.heartbeat], registers again when the control plane lost the instance, and reports it ready
 *   once its watches are synced and the readiness of [HealthPlugin], when installed, is not down;
 * - it lists and watches the endpoint slices and fills the [MeshDiscovery] of the clients from them;
 * - it lists and watches the access policies and lets a caller through the mesh listener only when it is an instance
 *   of the same service or a policy for this service names its service among the sources; a policy that names
 *   operations lets its sources call exactly those operations, refused with 403 before the body of any other call is
 *   read, and every other caller is denied until the policies are listed;
 * - it renews the certificate of the service through the authority at half of its lifetime, give or take a tenth
 *   drawn from the entropy of the service so that a fleet does not renew at once, and hands the new one with the
 *   anchors that came with it to the [MeshCredentials], without a restart; a failed attempt is tried again after a
 *   pause that grows to at most five minutes and an eighth of the remaining life, and a refusal waits the longest;
 * - on shutdown it deregisters the instance while the service announces it, before the listeners drain.
 *
 * It reaches the control plane and the authority through the targets [AgentConfiguration.controlPlane] and
 * [AgentConfiguration.authority] of [Clients], whose TLS context is [MeshCredentials.client]; the mesh listener of
 * [Server] uses [MeshCredentials.server]. It contributes the readiness indicators `mesh_agent`, `mesh_control_plane`,
 * degraded while the control plane has not confirmed the instance for three heartbeats and never down, and
 * `mesh_certificate`, which is degraded once a quarter of the life of the certificate remains and down once it
 * expired. Its heartbeats are spread by a fifth of their interval either way. It publishes
 * [AgentEvent]s, which the plugin `Logging` writes, and counts the renewals in `kortex.agent.certificate.renewals`
 * with the remaining life in `kortex.agent.certificate.remaining`.
 *
 * ```kotlin
 * val enrolled = enroll(crypto) {
 *     host = "authority.prod.example"
 *     trustDomain = "prod.example"
 *     anchors = listOf(root)
 *     token = joinToken
 * }
 * val credentials = MeshCredentials.of(crypto, enrolled.getOrThrow())
 * val found = MeshDiscovery()
 * service(scope, Dispatchers.IO) {
 *     install(Server) { mesh { port = Port(8444); tls = credentials.server } }
 *     install(Clients) {
 *         tls = credentials.client
 *         discovery = found
 *         target("control-plane") { mesh(host = "control-plane.prod.example", port = Port(8444)) }
 *         target("authority") { mesh(host = "control-plane.prod.example", port = Port(8444)) }
 *     }
 *     install(Agent) {
 *         this.crypto = crypto
 *         this.credentials = credentials
 *         discovery = found
 *         host = "10.0.0.7"
 *     }
 * }
 * ```
 *
 * @since 1.0.0
 */
public val Agent: Plugin<AgentBuilder, AgentConfiguration, MeshAgent> =
    createPlugin(name = "agent", configuration = ::AgentBuilder) {
        val settings = configuration
        val clients = requires(Clients)
        val server = requires(Server)
        val health = optional(HealthPlugin)
        val held = CompletableDeferred<MeshAgent>()
        val coordination = CompletableDeferred<Coordination>()
        contribute(Coordinations, DeferredCoordination(coordination))
        val access = Access(service = identity.name, trustDomain = settings.material().credentials.trustDomain)
        if (settings.isAccessEnforced) contribute(MeshAuthorizers, access)
        if (settings.isAccessEnforced) contribute(OperationGuards, access)
        val synced = HealthIndicator {
            val isSynced = held.await().isSynced
            Health.Up.takeIf { isSynced } ?: unsynced
        }
        contribute(HealthIndicators, IndicatorContribution(name = INDICATOR, indicator = synced))
        val certificate = HealthIndicator { held.await().certificateHealth() }
        contribute(HealthIndicators, IndicatorContribution(name = CERTIFICATE_INDICATOR, indicator = certificate))
        val registered = HealthIndicator { held.await().registrationHealth() }
        val controlPlane = IndicatorContribution(
            name = CONTROL_PLANE_INDICATOR,
            indicator = registered,
            impact = Impact.Degrading,
        )
        contribute(HealthIndicators, controlPlane)
        contribute(EventLogs, EventLog(AgentEvent.TOPIC) { event -> log(event) })
        contribute(TuningSources, TuningSource { section -> flow { emitAll(held.await().patchesOf(section)) } })
        contribute(FlagSources, FlagSource { flow { emitAll(held.await().flagDefinitions()) } })
        shutdown { agent ->
            announce {
                task(WITHDRAW_TASK) {
                    timeout = settings.heartbeat
                    action { agent.withdraw() }
                }
            }
            release {
                task(STOP_TASK) { action { agent.stop() } }
            }
        }
        start {
            val assembly = Assembly(
                settings = settings,
                clients = clients.get(),
                listeners = server.get(),
                health = health.get(),
                access = access,
            )
            val agent = agentOf(assembly)
            val api = clients.get().api(settings.controlPlane)
            coordination.complete(MeshCoordination(ControlPlaneCoordinationClient(api), timeSource))
            held.complete(agent)
            agent
        }
        started { held.await().begin(scope, dispatcher) }
    }
