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

import com.davils.kortex.controlplane.api.model.ControlPlaneAccessPolicy
import com.davils.kortex.controlplane.api.model.ControlPlaneConfig
import com.davils.kortex.controlplane.api.model.ControlPlaneEndpointSlice
import com.davils.kortex.controlplane.api.model.ControlPlaneFlag
import com.davils.kortex.controlplane.api.model.ControlPlaneInstance
import com.davils.kortex.controlplane.api.model.ControlPlanePeering
import com.davils.kortex.controlplane.api.model.ControlPlaneRole
import com.davils.kortex.controlplane.api.model.ControlPlaneRoleBinding
import com.davils.kortex.controlplane.api.model.ControlPlaneRollout
import com.davils.kortex.controlplane.api.model.ControlPlaneTrustBundle
import com.davils.kortex.controlplane.internal.access.Authorizer
import com.davils.kortex.controlplane.internal.cache.Cache
import com.davils.kortex.controlplane.internal.coordination.Coordinator
import com.davils.kortex.controlplane.internal.federation.BundleCheck
import com.davils.kortex.controlplane.internal.federation.Exports
import com.davils.kortex.controlplane.internal.registry.Kinds
import com.davils.kortex.controlplane.internal.registry.Resources
import com.davils.kortex.controlplane.internal.rollout.SignalStore
import com.davils.krypt.spiffe.TrustDomain
import com.davils.kvant.core.EtcdClient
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
) {
    val watchers: Watchers = Watchers()

    val instances: Resources<ControlPlaneInstance> = Resources(client, Kinds.instances)
    val endpointSlices: Resources<ControlPlaneEndpointSlice> = Resources(client, Kinds.endpointSlices)
    val roles: Resources<ControlPlaneRole> = Resources(client, Kinds.roles)
    val roleBindings: Resources<ControlPlaneRoleBinding> = Resources(client, Kinds.roleBindings)
    val accessPolicies: Resources<ControlPlaneAccessPolicy> = Resources(client, Kinds.accessPolicies)
    val rollouts: Resources<ControlPlaneRollout> = Resources(client, Kinds.rollouts)
    val configs: Resources<ControlPlaneConfig> = Resources(client, Kinds.configs)
    val flags: Resources<ControlPlaneFlag> = Resources(client, Kinds.flags)
    val trustBundles: Resources<ControlPlaneTrustBundle> = Resources(client, Kinds.trustBundles)
    val peerings: Resources<ControlPlanePeering> = Resources(client, Kinds.peerings)
    val signals: SignalStore = SignalStore(client)
    val coordinator: Coordinator = Coordinator(client)
    val instanceCache: Cache<ControlPlaneInstance> = Cache(client, Kinds.instances)
    val sliceCache: Cache<ControlPlaneEndpointSlice> = Cache(client, Kinds.endpointSlices)
    val roleCache: Cache<ControlPlaneRole> = Cache(client, Kinds.roles)
    val bindingCache: Cache<ControlPlaneRoleBinding> = Cache(client, Kinds.roleBindings)
    val policyCache: Cache<ControlPlaneAccessPolicy> = Cache(client, Kinds.accessPolicies)
    val rolloutCache: Cache<ControlPlaneRollout> = Cache(client, Kinds.rollouts)
    val configCache: Cache<ControlPlaneConfig> = Cache(client, Kinds.configs)
    val flagCache: Cache<ControlPlaneFlag> = Cache(client, Kinds.flags)
    val bundleCache: Cache<ControlPlaneTrustBundle> = Cache(client, Kinds.trustBundles)
    val peeringCache: Cache<ControlPlanePeering> = Cache(client, Kinds.peerings)
    val caches: List<Cache<*>> = listOf(
        instanceCache,
        sliceCache,
        roleCache,
        bindingCache,
        policyCache,
        rolloutCache,
        configCache,
        flagCache,
        bundleCache,
        peeringCache,
    )
    val exports: Exports = Exports(
        own = trustDomain,
        cell = locality.cell,
        peerings = peeringCache,
        slices = endpointSlices,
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
    )
    val sliceDesk: Desk<ControlPlaneEndpointSlice> = Desk(
        resources = endpointSlices,
        kind = Kinds.endpointSlices,
        authorizer = authorizer,
        cache = sliceCache,
        watchers = watchers,
        timeSource = timeSource,
    )
    val roleDesk: Desk<ControlPlaneRole> = Desk(
        resources = roles,
        kind = Kinds.roles,
        authorizer = authorizer,
        cache = roleCache,
        watchers = watchers,
        timeSource = timeSource,
    )
    val bindingDesk: Desk<ControlPlaneRoleBinding> = Desk(
        resources = roleBindings,
        kind = Kinds.roleBindings,
        authorizer = authorizer,
        cache = bindingCache,
        watchers = watchers,
        timeSource = timeSource,
    )
    val policyDesk: Desk<ControlPlaneAccessPolicy> = Desk(
        resources = accessPolicies,
        kind = Kinds.accessPolicies,
        authorizer = authorizer,
        cache = policyCache,
        watchers = watchers,
        timeSource = timeSource,
    )
    val rolloutDesk: Desk<ControlPlaneRollout> = Desk(
        resources = rollouts,
        kind = Kinds.rollouts,
        authorizer = authorizer,
        cache = rolloutCache,
        watchers = watchers,
        timeSource = timeSource,
    )
    val configDesk: Desk<ControlPlaneConfig> = Desk(
        resources = configs,
        kind = Kinds.configs,
        authorizer = authorizer,
        cache = configCache,
        watchers = watchers,
        timeSource = timeSource,
    )
    val flagDesk: Desk<ControlPlaneFlag> = Desk(
        resources = flags,
        kind = Kinds.flags,
        authorizer = authorizer,
        cache = flagCache,
        watchers = watchers,
        timeSource = timeSource,
    )
    val bundleDesk: Desk<ControlPlaneTrustBundle> = Desk(
        resources = trustBundles,
        kind = Kinds.trustBundles,
        authorizer = authorizer,
        cache = bundleCache,
        watchers = watchers,
        timeSource = timeSource,
    )
    val peeringDesk: Desk<ControlPlanePeering> = Desk(
        resources = peerings,
        kind = Kinds.peerings,
        authorizer = authorizer,
        cache = peeringCache,
        watchers = watchers,
        timeSource = timeSource,
    )
}
