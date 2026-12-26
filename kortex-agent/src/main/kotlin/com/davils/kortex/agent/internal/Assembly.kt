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

package com.davils.kortex.agent.internal

import com.davils.kaddon.core.addon.AddonContext
import com.davils.kapi.runtime.client.ApiClient
import com.davils.kapi.runtime.client.call.Timeout
import com.davils.knot.shutdown.ShutdownReason
import com.davils.kollect.core.health.HealthStatus
import com.davils.konfetti.core.publish.Emitter
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.agent.AgentConfiguration
import com.davils.kortex.agent.AgentEvent
import com.davils.kortex.agent.MeshAgent
import com.davils.kortex.agent.MeshCredentials
import com.davils.kortex.agent.MeshDiscovery
import com.davils.kortex.core.extension.StartRefusedException
import com.davils.kortex.network.api.controlplane.client.ControlPlaneAccessClient
import com.davils.kortex.network.api.controlplane.client.ControlPlaneConfigsClient
import com.davils.kortex.network.api.controlplane.client.ControlPlaneEndpointsClient
import com.davils.kortex.network.api.controlplane.client.ControlPlaneFederationClient
import com.davils.kortex.network.api.controlplane.client.ControlPlaneFlagsClient
import com.davils.kortex.network.api.controlplane.client.ControlPlaneInstancesClient
import com.davils.kortex.network.api.controlplane.model.ControlPlaneAccessPolicy
import com.davils.kortex.network.api.controlplane.model.ControlPlaneEndpoint
import com.davils.kortex.network.api.controlplane.model.ControlPlaneEndpointSlice
import com.davils.kortex.network.api.controlplane.model.ControlPlaneInstance
import com.davils.kortex.network.api.controlplane.model.ControlPlaneInstanceSpec
import com.davils.kortex.network.api.controlplane.model.ControlPlaneInstanceStatus
import com.davils.kortex.network.api.controlplane.model.ControlPlaneKind
import com.davils.kortex.network.api.controlplane.model.ControlPlaneLocality
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMeshEndpoint
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMetadata
import com.davils.kortex.network.api.controlplane.model.ControlPlaneTrustBundle
import com.davils.kortex.network.client.ServiceClients
import com.davils.kortex.network.enrollment.renew
import com.davils.kortex.network.enrollment.renewal.Renewal
import com.davils.kortex.network.enrollment.renewal.RenewalSchedule
import com.davils.kortex.network.enrollment.renewal.Validity
import com.davils.kortex.network.enrollment.trustBundle
import com.davils.kortex.network.server.Listeners
import com.davils.kortex.network.server.standard.HealthReports
import kotlinx.coroutines.launch
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val DRAIN: String = "control-plane.drain"
private const val ATTEMPTS: Int = 3
private val leastSilence: Duration = 1.seconds

internal class Assembly(
    val settings: AgentConfiguration,
    val clients: ServiceClients,
    val listeners: Listeners,
    val health: () -> HealthReports?,
    val access: Access,
)

internal fun instanceOf(advertised: Advertised, meshPort: Int?, ipc: String?, isReady: Boolean): ControlPlaneInstance {
    val name = advertised.name
    val host = advertised.host.removeSurrounding(prefix = "[", suffix = "]")
    val mesh = meshPort?.let { port -> ControlPlaneMeshEndpoint(host = host, port = port) }
    val local = ipc?.takeIf { advertised.hostId != null }
    val endpoint = ControlPlaneEndpoint(instance = name, mesh = mesh, ipc = local, host = advertised.hostId)
    val spec = ControlPlaneInstanceSpec(
        service = advertised.service,
        version = advertised.version,
        endpoint = endpoint,
        zone = advertised.zone,
    )
    return ControlPlaneInstance(
        metadata = ControlPlaneMetadata(name = name),
        spec = spec,
        status = ControlPlaneInstanceStatus(ready = isReady),
        ttlSeconds = advertised.ttl.inWholeSeconds.toInt(),
    )
}

internal fun validityOf(credentials: MeshCredentials): Validity = Validity(credentials.current.identity.certificate)

internal fun isReadyOf(isSynced: Boolean, status: HealthStatus?): Boolean = isSynced && status != HealthStatus.Down

private fun decidingOf(assembly: Assembly): Set<String> {
    val settings = assembly.settings
    val targets = assembly.clients.configuration.targets
    return setOf(settings.controlPlane, settings.authority).mapTo(mutableSetOf()) { name ->
        targets[name]?.identity ?: name
    }
}

internal fun AddonContext.agentOf(assembly: Assembly): MeshAgent {
    val settings = assembly.settings
    val material = settings.material()
    val credentials = material.credentials
    val subject = credentials.subject
    val isOwn = serviceOf(subject, credentials.trustDomain) == host.name
    if (!isOwn) throw StartRefusedException("The certificate of the service is that of another service: $subject")
    credentials.decideBy(decidingOf(assembly))
    val api = assembly.clients.api(settings.controlPlane)
    val discovery = settings.discovery
    discovery?.locate(settings.zone)
    val tuning = ConfigTuning(service = host.name, instance = host.instance.toString())
    val feed = FlagFeed(host.name)
    val meshed = listOfNotNull(
        discovery?.let { found -> slicesInformerOf(found, settings, api) },
        policiesInformerOf(assembly, api).takeIf { settings.isAccessEnforced },
    )
    val told = listOf(
        informerOf(
            kind = ControlPlaneKind.CONFIGS,
            source = configsOf(ControlPlaneConfigsClient(api)),
            pause = settings.heartbeat,
            changed = tuning::update,
        ),
        informerOf(
            kind = ControlPlaneKind.FLAGS,
            source = flagsOf(ControlPlaneFlagsClient(api)),
            pause = settings.heartbeat,
            changed = feed::update,
        ),
        bundlesInformerOf(assembly, material, api),
    )
    val informers = meshed + told
    meters.observeAges(informers.associateBy { informer -> informer.resource })
    val health = assembly.health
    val readiness: suspend () -> Boolean = {
        val report = health()?.readiness()
        isReadyOf(isSynced = informers.all { informer -> informer.isSynced }, status = report?.status)
    }
    val registration = registrationOf(
        assembly = assembly,
        advertised = advertisedOf(settings),
        readiness = readiness,
        tuning = tuning,
        placed = { locality -> discovery?.place(locality) },
    )
    val renewal = renewalOf(assembly, material)
    val refresh = refreshOf(assembly, material)
    val tasks = Tasks(registration = registration, informers = informers, renewal = renewal, refresh = refresh)
    return MeshAgent(
        credentials = credentials,
        discovery = discovery,
        tasks = tasks,
        certificateHealth = { RenewalSchedule.healthOf(validityOf(credentials), clock.now()) },
        registrationHealth = registration::health,
        admissionHealth = registration::admission,
        tuning = tuning,
        flags = feed,
    )
}

private fun AddonContext.slicesInformerOf(
    discovery: MeshDiscovery,
    settings: AgentConfiguration,
    api: ApiClient,
): Informer<ControlPlaneEndpointSlice> {
    val instance = host.instance.toString()
    return informerOf(
        kind = ControlPlaneKind.ENDPOINTSLICES,
        source = slicesOf(ControlPlaneEndpointsClient(api)),
        pause = settings.heartbeat,
    ) { known ->
        discovery.replace(
            knownTo(discovery = discovery, slices = known, hostId = settings.hostId, caller = instance),
        )
    }
}

private fun AddonContext.policiesInformerOf(assembly: Assembly, api: ApiClient): Informer<ControlPlaneAccessPolicy> =
    informerOf(
        kind = ControlPlaneKind.ACCESSPOLICIES,
        source = policiesOf(ControlPlaneAccessClient(api)),
        pause = assembly.settings.heartbeat,
        changed = assembly.access::update,
    )

private fun AddonContext.bundlesInformerOf(
    assembly: Assembly,
    material: Material,
    api: ApiClient,
): Informer<ControlPlaneTrustBundle> = informerOf(
    kind = ControlPlaneKind.TRUSTBUNDLES,
    source = trustBundlesOf(ControlPlaneFederationClient(api)),
    pause = assembly.settings.heartbeat,
) { known ->
    material.credentials.federate(peersOf(material.crypto, known.values))
    assembly.access.federate(domains = cellsOf(known.values), regions = regionsOf(known.values))
}

private fun knownTo(
    discovery: MeshDiscovery,
    slices: Map<String, ControlPlaneEndpointSlice>,
    hostId: String?,
    caller: String,
): Map<String, Destinations> = endpointsOf(
    slices = slices,
    hostId = hostId,
    zone = discovery.zone,
    caller = caller,
    cell = discovery.cell,
)

private fun <T> AddonContext.informerOf(
    kind: ControlPlaneKind,
    source: Source<T>,
    pause: Duration,
    changed: (Map<String, T>) -> Unit,
): Informer<T> {
    val emitter = Emitter(events, AgentEvent.TOPIC)
    return Informer(
        resource = kind.value,
        source = source,
        pause = pause,
        unread = { reason -> emitter.send(AgentEvent.ListFailed(resource = kind.value, reason = reason)) },
        timeSource = timeSource,
        entropy = entropy,
        changed = changed,
    )
}

private fun AddonContext.advertisedOf(settings: AgentConfiguration): Advertised = Advertised(
    name = host.instance.toString(),
    service = host.name,
    version = host.version.toString(),
    host = settings.host,
    hostId = settings.hostId,
    zone = settings.zone,
    ttl = settings.instanceTtl,
)

private fun AddonContext.renewalOf(assembly: Assembly, material: Material): Renewal<Fresh> {
    val settings = assembly.settings
    val credentials = material.credentials
    val validity = { validityOf(credentials) }
    val acceptance = Acceptance(crypto = material.crypto, credentials = credentials, clock = clock)
    return Renewal(
        renewing = {
            val renewed = renew(
                clients = assembly.clients,
                crypto = material.crypto,
                service = settings.authority,
                keyType = settings.keyType,
            )
            acceptance.checked(issued = renewed, isRecovered = false)
        },
        validity = validity,
        rotate = credentials::rotate,
        recovering = settings.recovery?.let { recover ->
            { acceptance.checked(issued = recover(), isRecovered = true) }
        },
        clock = clock,
        entropy = entropy,
        report = RenewalReports(events = events, meters = meters, validity = validity, clock = clock),
    )
}

private fun AddonContext.refreshOf(assembly: Assembly, material: Material): BundleRefresh {
    val settings = assembly.settings
    val agentEvents = Emitter(events, AgentEvent.TOPIC)
    return BundleRefresh(
        fetch = { trustBundle(clients = assembly.clients, crypto = material.crypto, service = settings.authority) },
        apply = material.credentials::refresh,
        interval = settings.bundleRefresh,
        entropy = entropy,
        timeSource = timeSource,
        report = { failure -> agentEvents.emit { AgentEvent.AnchorsNotRead(failure) } },
    )
}

private fun AddonContext.registrationOf(
    assembly: Assembly,
    advertised: Advertised,
    readiness: suspend () -> Boolean,
    tuning: ConfigTuning,
    placed: (ControlPlaneLocality?) -> Unit,
): Registration {
    val settings = assembly.settings
    val listeners = assembly.listeners
    val silence = (settings.heartbeat / ATTEMPTS).coerceAtLeast(leastSilence)
    val api = assembly.clients.api(settings.controlPlane) { timeout = Timeout(request = silence, socket = silence) }
    val registrationEvents = Emitter(events, AgentEvent.TOPIC)
    return Registration(
        client = ControlPlaneInstancesClient(api),
        name = advertised.name,
        describe = { isReady ->
            val ipc = listeners.ipcAddress?.toString()
            instanceOf(advertised = advertised, meshPort = listeners.meshPort, ipc = ipc, isReady = isReady)
        },
        readiness = readiness,
        interval = settings.heartbeat,
        entropy = entropy,
        timeSource = timeSource,
        report = { event -> registrationEvents.emit { event } },
        signals = { signalsOf(meters).copy(applied = tuning.acknowledgements()) },
        orders = Orders(
            placed = placed,
            drained = { val _ = scope.launch(dispatcher) { shutdown.initiate(ShutdownReason.Requested(DRAIN)) } },
        ),
    )
}
