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

package com.davils.kortex.controlplane.internal.api

import com.davils.kortex.controlplane.ControlPlaneBuilder
import com.davils.kortex.controlplane.ControlPlaneEvent
import com.davils.kortex.controlplane.internal.access.Authorizer
import com.davils.kortex.controlplane.internal.cache.Cache
import com.davils.kortex.controlplane.internal.coordination.Coordinator
import com.davils.kortex.controlplane.internal.federation.BundleCheck
import com.davils.kortex.controlplane.internal.federation.Exports
import com.davils.kortex.controlplane.internal.fleet.Drains
import com.davils.kortex.controlplane.internal.registry.Exclusive
import com.davils.kortex.controlplane.internal.registry.Kinds
import com.davils.kortex.controlplane.internal.registry.Resources
import com.davils.kortex.controlplane.internal.rollout.Sampling
import com.davils.kortex.controlplane.internal.rollout.SignalStore
import com.davils.kortex.controlplane.internal.rollout.isClashing
import com.davils.kortex.network.api.controlplane.model.ControlPlaneAccessPolicy
import com.davils.kortex.network.api.controlplane.model.ControlPlaneConfig
import com.davils.kortex.network.api.controlplane.model.ControlPlaneEndpointSlice
import com.davils.kortex.network.api.controlplane.model.ControlPlaneFlag
import com.davils.kortex.network.api.controlplane.model.ControlPlaneFleet
import com.davils.kortex.network.api.controlplane.model.ControlPlaneInstance
import com.davils.kortex.network.api.controlplane.model.ControlPlanePeering
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRole
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRoleBinding
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRollout
import com.davils.kortex.network.api.controlplane.model.ControlPlaneTrustBundle
import com.davils.krypt.spiffe.TrustDomain
import com.davils.kvant.core.EtcdClient
import kotlinx.coroutines.sync.Semaphore
import kotlin.time.Duration
import kotlin.time.TimeSource

internal class Parts(
    val client: EtcdClient,
    trustDomain: TrustDomain,
    admins: Set<String>,
    val instanceTtl: Duration,
    val locality: Placing,
    val federation: BundleCheck? = null,
    timeSource: TimeSource.WithComparableMarks = TimeSource.Monotonic,
    val report: (ControlPlaneEvent) -> Unit = {},
    maxInstances: Int = ControlPlaneBuilder.DEFAULT_MAX_INSTANCES,
    maxWatches: Int = ControlPlaneBuilder.DEFAULT_MAX_WATCHES,
) {
    val watchers: Watchers = Watchers(maxWatches = maxWatches, timeSource = timeSource, report = report)
    private val fallbacks: Semaphore = Semaphore(FALLBACKS)

    val instances: Resources<ControlPlaneInstance> = Resources(client, Kinds.instances)
    val endpointSlices: Resources<ControlPlaneEndpointSlice> = Resources(client, Kinds.endpointSlices)
    val roles: Resources<ControlPlaneRole> = Resources(client, Kinds.roles)
    val roleBindings: Resources<ControlPlaneRoleBinding> = Resources(client, Kinds.roleBindings)
    val accessPolicies: Resources<ControlPlaneAccessPolicy> = Resources(client, Kinds.accessPolicies)
    val fleets: Resources<ControlPlaneFleet> = Resources(client, Kinds.fleets)
    val rollouts: Resources<ControlPlaneRollout> = Resources(client, Kinds.rollouts)
    val configs: Resources<ControlPlaneConfig> = Resources(client, Kinds.configs)
    val flags: Resources<ControlPlaneFlag> = Resources(client, Kinds.flags)
    val trustBundles: Resources<ControlPlaneTrustBundle> = Resources(client, Kinds.trustBundles)
    val peerings: Resources<ControlPlanePeering> = Resources(client, Kinds.peerings)
    val signals: SignalStore = SignalStore(client)
    val refusals: ConfigRefusals = ConfigRefusals(report)
    val drains: Drains = Drains(client = client, instances = instances, fleets = fleets, report = report)
    val coordinator: Coordinator = Coordinator(client)
    val instanceCache: Cache<ControlPlaneInstance> = Cache(client, Kinds.instances, report = report)
    val quota: InstanceQuota = InstanceQuota(cache = instanceCache, maxPerService = maxInstances, report = report)
    val sampling: Sampling = Sampling(instanceCache)
    val sliceCache: Cache<ControlPlaneEndpointSlice> = Cache(client, Kinds.endpointSlices, report = report)
    val roleCache: Cache<ControlPlaneRole> = Cache(client, Kinds.roles, report = report)
    val bindingCache: Cache<ControlPlaneRoleBinding> = Cache(client, Kinds.roleBindings, report = report)
    val policyCache: Cache<ControlPlaneAccessPolicy> = Cache(client, Kinds.accessPolicies, report = report)
    val fleetCache: Cache<ControlPlaneFleet> = Cache(client, Kinds.fleets, report = report)
    val rolloutCache: Cache<ControlPlaneRollout> = Cache(client, Kinds.rollouts, report = report)
    val configCache: Cache<ControlPlaneConfig> = Cache(client, Kinds.configs, report = report)
    val flagCache: Cache<ControlPlaneFlag> = Cache(client, Kinds.flags, report = report)
    val bundleCache: Cache<ControlPlaneTrustBundle> = Cache(client, Kinds.trustBundles, report = report)
    val peeringCache: Cache<ControlPlanePeering> = Cache(client, Kinds.peerings, report = report)
    val caches: List<Cache<*>> = listOf(
        instanceCache,
        sliceCache,
        roleCache,
        bindingCache,
        policyCache,
        fleetCache,
        rolloutCache,
        configCache,
        flagCache,
        bundleCache,
        peeringCache,
    )
    val authorizer: Authorizer = Authorizer(
        trustDomain = trustDomain,
        admins = admins,
        roles = roles,
        bindings = roleBindings,
        roleCache = roleCache,
        bindingCache = bindingCache,
    )
    val instanceDesk: Desk<ControlPlaneInstance> = Desk(
        resources = instances,
        kind = Kinds.instances,
        authorizer = authorizer,
        cache = instanceCache,
        watchers = watchers,
        timeSource = timeSource,
        fallbacks = fallbacks,
    )
    val sliceDesk: Desk<ControlPlaneEndpointSlice> = Desk(
        resources = endpointSlices,
        kind = Kinds.endpointSlices,
        authorizer = authorizer,
        cache = sliceCache,
        watchers = watchers,
        timeSource = timeSource,
        fallbacks = fallbacks,
    )
    val exports: Exports = Exports(
        own = trustDomain,
        cell = locality.cell,
        peerings = peeringCache,
        slices = sliceDesk,
        timeSource = timeSource,
    )
    val roleDesk: Desk<ControlPlaneRole> = Desk(
        resources = roles,
        kind = Kinds.roles,
        authorizer = authorizer,
        cache = roleCache,
        watchers = watchers,
        timeSource = timeSource,
        fallbacks = fallbacks,
    )
    val bindingDesk: Desk<ControlPlaneRoleBinding> = Desk(
        resources = roleBindings,
        kind = Kinds.roleBindings,
        authorizer = authorizer,
        cache = bindingCache,
        watchers = watchers,
        timeSource = timeSource,
        fallbacks = fallbacks,
    )
    val policyDesk: Desk<ControlPlaneAccessPolicy> = Desk(
        resources = accessPolicies,
        kind = Kinds.accessPolicies,
        authorizer = authorizer,
        cache = policyCache,
        watchers = watchers,
        timeSource = timeSource,
        fallbacks = fallbacks,
    )
    val fleetDesk: Desk<ControlPlaneFleet> = Desk(
        resources = fleets,
        kind = Kinds.fleets,
        authorizer = authorizer,
        cache = fleetCache,
        watchers = watchers,
        timeSource = timeSource,
        fallbacks = fallbacks,
    )
    val rolloutDesk: Desk<ControlPlaneRollout> = Desk(
        resources = rollouts,
        kind = Kinds.rollouts,
        authorizer = authorizer,
        cache = rolloutCache,
        watchers = watchers,
        timeSource = timeSource,
        fallbacks = fallbacks,
        exclusive = Exclusive(client = client, kind = Kinds.rollouts, resources = rollouts, isClashing = ::isClashing),
    )
    val configDesk: Desk<ControlPlaneConfig> = Desk(
        resources = configs,
        kind = Kinds.configs,
        authorizer = authorizer,
        cache = configCache,
        watchers = watchers,
        timeSource = timeSource,
        fallbacks = fallbacks,
        exclusive = Exclusive(client = client, kind = Kinds.configs, resources = configs) { next, other ->
            next.service == other.service && next.section == other.section
        },
    )
    val flagDesk: Desk<ControlPlaneFlag> = Desk(
        resources = flags,
        kind = Kinds.flags,
        authorizer = authorizer,
        cache = flagCache,
        watchers = watchers,
        timeSource = timeSource,
        fallbacks = fallbacks,
        exclusive = Exclusive(client = client, kind = Kinds.flags, resources = flags) { next, other ->
            next.service == other.service && next.flag == other.flag
        },
    )
    val bundleDesk: Desk<ControlPlaneTrustBundle> = Desk(
        resources = trustBundles,
        kind = Kinds.trustBundles,
        authorizer = authorizer,
        cache = bundleCache,
        watchers = watchers,
        timeSource = timeSource,
        fallbacks = fallbacks,
    )
    val peeringDesk: Desk<ControlPlanePeering> = Desk(
        resources = peerings,
        kind = Kinds.peerings,
        authorizer = authorizer,
        cache = peeringCache,
        watchers = watchers,
        timeSource = timeSource,
        fallbacks = fallbacks,
        exclusive = Exclusive(client = client, kind = Kinds.peerings, resources = peerings) { next, other ->
            next.cell == other.cell
        },
    )

    private companion object {
        private const val FALLBACKS: Int = 4
    }
}
