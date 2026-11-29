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

package com.davils.kortex.agent.internal

import com.davils.kollect.core.health.HealthStatus
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.agent.AgentConfiguration
import com.davils.kortex.agent.MeshAgent
import com.davils.kortex.authority.renew
import com.davils.kortex.client.ServiceClients
import com.davils.kortex.controlplane.api.client.ControlPlaneAccessClient
import com.davils.kortex.controlplane.api.client.ControlPlaneEndpointsClient
import com.davils.kortex.controlplane.api.client.ControlPlaneInstancesClient
import com.davils.kortex.controlplane.api.model.ControlPlaneEndpoint
import com.davils.kortex.controlplane.api.model.ControlPlaneInstance
import com.davils.kortex.controlplane.api.model.ControlPlaneInstanceSpec
import com.davils.kortex.controlplane.api.model.ControlPlaneInstanceStatus
import com.davils.kortex.controlplane.api.model.ControlPlaneMeshEndpoint
import com.davils.kortex.controlplane.api.model.ControlPlaneMetadata
import com.davils.kortex.core.plugin.Pipeline
import com.davils.kortex.server.Listeners
import com.davils.kortex.server.standard.HealthReports

internal class Assembly(
    val settings: AgentConfiguration,
    val clients: ServiceClients,
    val listeners: Listeners,
    val health: HealthReports?,
    val access: Access,
)

internal fun instanceOf(advertised: Advertised, meshPort: Int?, ipc: String?, isReady: Boolean): ControlPlaneInstance {
    val name = advertised.name
    val mesh = meshPort?.let { port -> ControlPlaneMeshEndpoint(host = advertised.host, port = port) }
    val local = ipc?.takeIf { advertised.hostId != null }
    val endpoint = ControlPlaneEndpoint(instance = name, mesh = mesh, ipc = local, host = advertised.hostId)
    val spec = ControlPlaneInstanceSpec(service = advertised.service, version = advertised.version, endpoint = endpoint)
    return ControlPlaneInstance(
        metadata = ControlPlaneMetadata(name = name),
        spec = spec,
        status = ControlPlaneInstanceStatus(ready = isReady),
        ttlSeconds = advertised.ttl.inWholeSeconds.toInt(),
    )
}

internal fun isReadyOf(isSynced: Boolean, status: HealthStatus?): Boolean = isSynced && status != HealthStatus.Down

internal fun Pipeline.agentOf(assembly: Assembly): MeshAgent {
    val settings = assembly.settings
    val material = settings.material()
    val credentials = material.credentials
    val subject = credentials.subject
    check(serviceOf(subject, credentials.trustDomain) == identity.name) {
        "The certificate of the service is that of another service: $subject"
    }
    val api = assembly.clients.api(settings.controlPlane)
    val discovery = settings.discovery
    val hostId = settings.hostId
    val slices = discovery?.let { found ->
        Informer(slicesOf(ControlPlaneEndpointsClient(api)), settings.heartbeat) { known ->
            found.replace(endpointsOf(known, hostId))
        }
    }
    val policies = Informer(policiesOf(ControlPlaneAccessClient(api)), settings.heartbeat, assembly.access::update)
    val informers = listOfNotNull(slices, policies.takeIf { settings.isAccessEnforced })
    val health = assembly.health
    val readiness: suspend () -> Boolean = {
        val report = health?.readiness()
        isReadyOf(isSynced = informers.all { informer -> informer.isSynced }, status = report?.status)
    }
    val advertised = Advertised(
        name = identity.instance.toString(),
        service = identity.name,
        version = identity.version.toString(),
        host = settings.host,
        hostId = settings.hostId,
        ttl = settings.instanceTtl,
    )
    val listeners = assembly.listeners
    val registration = Registration(
        client = ControlPlaneInstancesClient(api),
        name = advertised.name,
        describe = { isReady ->
            val ipc = listeners.ipcAddress?.toString()
            instanceOf(advertised = advertised, meshPort = listeners.meshPort, ipc = ipc, isReady = isReady)
        },
        readiness = readiness,
        interval = settings.heartbeat,
    )
    val renewal = Renewal(
        renewing = {
            val renewed = renew(
                clients = assembly.clients,
                crypto = material.crypto,
                service = settings.authority,
                keyType = settings.keyType,
            )
            renewed.getOrNull()
        },
        expiry = { credentials.current.identity.certificate.notAfter },
        rotate = credentials::rotate,
        clock = clock,
        floor = settings.heartbeat,
    )
    val tasks = Tasks(registration = registration, informers = informers, renewal = renewal)
    return MeshAgent(credentials = credentials, discovery = discovery, tasks = tasks)
}
