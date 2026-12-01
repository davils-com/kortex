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
import com.davils.kortex.controlplane.api.model.ControlPlaneEndpointSlice
import com.davils.kortex.controlplane.api.model.ControlPlaneInstance
import com.davils.kortex.controlplane.api.model.ControlPlaneRole
import com.davils.kortex.controlplane.api.model.ControlPlaneRoleBinding
import com.davils.kortex.controlplane.internal.access.Authorizer
import com.davils.kortex.controlplane.internal.coordination.Coordinator
import com.davils.kortex.controlplane.internal.registry.Kinds
import com.davils.kortex.controlplane.internal.registry.Resources
import com.davils.krypt.spiffe.TrustDomain
import com.davils.kvant.core.EtcdClient
import kotlin.time.Duration

internal class Parts(
    val client: EtcdClient,
    trustDomain: TrustDomain,
    admins: Set<String>,
    val instanceTtl: Duration,
) {
    val instances: Resources<ControlPlaneInstance> = Resources(client, Kinds.instances)
    val endpointSlices: Resources<ControlPlaneEndpointSlice> = Resources(client, Kinds.endpointSlices)
    val roles: Resources<ControlPlaneRole> = Resources(client, Kinds.roles)
    val roleBindings: Resources<ControlPlaneRoleBinding> = Resources(client, Kinds.roleBindings)
    val accessPolicies: Resources<ControlPlaneAccessPolicy> = Resources(client, Kinds.accessPolicies)
    val coordinator: Coordinator = Coordinator(client)
    val authorizer: Authorizer = Authorizer(
        trustDomain = trustDomain,
        admins = admins,
        roles = roles,
        bindings = roleBindings,
    )
    val instanceDesk: Desk<ControlPlaneInstance> = Desk(instances, Kinds.instances, authorizer)
    val sliceDesk: Desk<ControlPlaneEndpointSlice> = Desk(endpointSlices, Kinds.endpointSlices, authorizer)
    val roleDesk: Desk<ControlPlaneRole> = Desk(roles, Kinds.roles, authorizer)
    val bindingDesk: Desk<ControlPlaneRoleBinding> = Desk(roleBindings, Kinds.roleBindings, authorizer)
    val policyDesk: Desk<ControlPlaneAccessPolicy> = Desk(accessPolicies, Kinds.accessPolicies, authorizer)
}
