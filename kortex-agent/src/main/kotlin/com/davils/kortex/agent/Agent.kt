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

import com.davils.kaddon.core.addon.Addon
import com.davils.kaddon.core.addon.createAddon
import com.davils.kollect.core.health.Health
import com.davils.kollect.core.health.HealthIndicator
import com.davils.kollect.core.health.Impact
import com.davils.kollect.core.health.ReasonCode
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.agent.internal.Access
import com.davils.kortex.agent.internal.AgentTuning
import com.davils.kortex.agent.internal.Assembly
import com.davils.kortex.agent.internal.MeshCoordination
import com.davils.kortex.agent.internal.agentOf
import com.davils.kortex.agent.internal.log
import com.davils.kortex.core.coordination.Coordination
import com.davils.kortex.core.coordination.Coordinations
import com.davils.kortex.core.coordination.DeferredCoordination
import com.davils.kortex.core.extension.explained
import com.davils.kortex.core.flags.FlagSource
import com.davils.kortex.core.flags.FlagSources
import com.davils.kortex.core.health.HealthIndicators
import com.davils.kortex.core.health.IndicatorContribution
import com.davils.kortex.core.logging.EventLog
import com.davils.kortex.core.logging.EventLogs
import com.davils.kortex.core.tuning.TuningSources
import com.davils.kortex.network.api.controlplane.client.ControlPlaneCoordinationClient
import com.davils.kortex.network.client.Clients
import com.davils.kortex.network.server.MeshAuthorizers
import com.davils.kortex.network.server.OperationGuards
import com.davils.kortex.network.server.Server
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlin.time.Duration.Companion.seconds
import com.davils.kortex.network.server.standard.Health as HealthAddon

private const val INDICATOR: String = "mesh_agent"
private const val CERTIFICATE_INDICATOR: String = "mesh_certificate"
private const val CONTROL_PLANE_INDICATOR: String = "mesh_control_plane"
private const val REGISTRATION_INDICATOR: String = "mesh_registration"
private const val WITHDRAW_TASK: String = "agent.withdraw"
private const val WITHDRAW_MARGIN_SECONDS: Int = 1

private val unsynced: Health = Health.down(ReasonCode.Reported)

/**
 * The agent of a service on the mesh, which runs in every instance like a kubelet:
 *
 * - it registers the instance with the control plane under its instance id, with the mesh listener at
 *   [AgentConfiguration.host] and, with a [AgentConfiguration.hostId], its IPC listener; it sends a heartbeat every
 *   [AgentConfiguration.heartbeat], registers again when the control plane lost the instance, and reports it ready
 *   once its watches are synced and the readiness of [HealthAddon], when installed, is not down;
 * - it lists and watches the endpoint slices and fills the [MeshDiscovery] of the clients from them;
 * - it lists and watches the access policies and lets a caller through the mesh listener only when it is an instance
 *   of the same service or a policy for this service names its service among the sources; a policy that names
 *   operations lets its sources call exactly those operations, refused with 403 before the body of any other call is
 *   read, and every other caller is denied until the policies are listed; a route or a WebSocket channel is opened to
 *   such a source by its name, see [com.davils.kortex.network.server.RouteContribution];
 * - it renews the certificate of the service through the authority at half of its lifetime, give or take a tenth
 *   drawn from the entropy of the service so that a fleet does not renew at once, and hands the new one with the
 *   anchors that came with it to the [MeshCredentials], without a restart; a failed attempt is tried again after a
 *   pause that grows to at most five minutes and an eighth of the remaining life, and a refusal waits the longest;
 * - when the control plane orders the instance to drain, with the answer to a heartbeat, it starts the shutdown of the
 *   service once, as if the platform had stopped it; starting another instance is up to the platform;
 * - on shutdown it deregisters the instance while the service announces it and keeps serving for
 *   [AgentConfiguration.settle], before the listeners drain, so that callers that have not read the change yet lose no
 *   call.
 *
 * It reaches the control plane and the authority through the targets [AgentConfiguration.controlPlane] and
 * [AgentConfiguration.authority] of [Clients], whose TLS context is [MeshCredentials.client]; the mesh listener of
 * [Server] uses [MeshCredentials.server]. It contributes the readiness indicators `mesh_agent`, `mesh_control_plane`,
 * degraded while the control plane has not confirmed the instance for three heartbeats and never down,
 * `mesh_registration`, down while the control plane refuses an instance with 400 or 403 that it never confirmed, so
 * that a rollout of instances nobody can reach stops, and `mesh_certificate`, which is degraded once a quarter of the
 * life of the certificate remains and down once it expired. An instance that was confirmed once stays ready whatever
 * the control plane answers, and so does every instance while the control plane does not answer. Its heartbeats are
 * spread by a fifth of their interval either way. It publishes [AgentEvent]s, which the addon `Logging` writes, and
 * counts the renewals in `kortex.agent.certificate.renewals` with the remaining life in
 * `kortex.agent.certificate.remaining`.
 *
 * ```kotlin
 * val enrolled = enroll(crypto) {
 *     hosts = listOf("control-plane-1.prod.example", "control-plane-2.prod.example")
 *     service = "control-plane"
 *     trustDomain = "prod.example"
 *     anchors = listOf(root)
 *     token = joinToken
 * }
 * val credentials = MeshCredentials.of(crypto, checkNotNull(enrolled.getOrNull()))
 * val found = MeshDiscovery()
 * kortex {
 *     identity { name = "payments"; version = SemanticVersion.parse("1.0.0") }
 *     kaddon {
 *         install(Server) { mesh { port = Port(8444); tls = credentials.server } }
 *         install(Clients) {
 *             tls = credentials.client
 *             discovery = found
 *             target("control-plane") {
 *                 mesh(host = "control-plane-1.prod.example", port = Port(8444))
 *                 mesh(host = "control-plane-2.prod.example", port = Port(8444))
 *             }
 *         }
 *         install(Agent) {
 *             this.crypto = crypto
 *             this.credentials = credentials
 *             discovery = found
 *             authority = "control-plane"
 *             host = "10.0.0.7"
 *         }
 *     }
 * }
 * ```
 *
 * @since 1.0.0
 */
public val Agent: Addon<AgentBuilder, AgentConfiguration, MeshAgent> =
    createAddon(id = "com.davils.kortex.agent", configuration = ::AgentBuilder) {
        val settings = configuration
        val clients = requires(Clients)
        val server = requires(Server)
        val health = optional(HealthAddon)
        val held = CompletableDeferred<MeshAgent>()
        val coordination = CompletableDeferred<Coordination>()
        extend(Coordinations, DeferredCoordination(coordination))
        val access = Access(service = host.name, trustDomain = settings.material().credentials.trustDomain)
        if (settings.isAccessEnforced) extend(MeshAuthorizers, access)
        if (settings.isAccessEnforced) extend(OperationGuards, access)
        val synced = HealthIndicator {
            val isSynced = held.await().isSynced
            Health.Up.takeIf { isSynced } ?: unsynced
        }
        extend(HealthIndicators, IndicatorContribution(name = INDICATOR, indicator = synced))
        val certificate = HealthIndicator { held.await().certificateHealth() }
        extend(HealthIndicators, IndicatorContribution(name = CERTIFICATE_INDICATOR, indicator = certificate))
        val registered = HealthIndicator { held.await().registrationHealth() }
        val controlPlane = IndicatorContribution(
            name = CONTROL_PLANE_INDICATOR,
            indicator = registered,
            impact = Impact.Degrading,
        )
        extend(HealthIndicators, controlPlane)
        val admitted = HealthIndicator { held.await().admissionHealth() }
        extend(HealthIndicators, IndicatorContribution(name = REGISTRATION_INDICATOR, indicator = admitted))
        extend(EventLogs, EventLog(AgentEvent.TOPIC) { event -> log(event) })
        extend(TuningSources, AgentTuning(held))
        extend(FlagSources, FlagSource { flow { emitAll(held.await().flagDefinitions()) } })
        shutdown { agent ->
            announce {
                task(WITHDRAW_TASK) {
                    timeout = settings.heartbeat + settings.settle + WITHDRAW_MARGIN_SECONDS.seconds
                    action { agent.withdraw(limit = settings.heartbeat, settle = settings.settle) }
                }
            }
        }
        stop { agent -> agent.stop() }
        start {
            val assembly = Assembly(
                settings = settings,
                clients = clients.get(),
                listeners = server.get(),
                health = health::get,
                access = access,
            )
            val agent = explained { agentOf(assembly) }
            val reached = MeshCoordination(
                client = ControlPlaneCoordinationClient(clients.get().api(settings.controlPlane)),
                writes = ControlPlaneCoordinationClient(clients.get().apiOnce(settings.controlPlane)),
                timeSource = timeSource,
                clock = clock,
            )
            coordination.complete(reached)
            held.complete(agent)
            agent
        }
        started { held.await().begin(scope, dispatcher) }
    }
