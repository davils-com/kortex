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

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.map
import com.davils.kortex.controlplane.internal.api.Parts
import com.davils.kortex.controlplane.internal.controller.Leadership
import com.davils.kortex.network.api.controlplane.model.ControlPlaneAccessPolicy
import com.davils.kortex.network.api.controlplane.model.ControlPlaneEndpointSlice
import com.davils.kortex.network.api.controlplane.model.ControlPlaneInstance
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRole
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRoleBinding

/**
 * The registry of a mesh as the service that runs the control plane holds it: it may read and write every resource
 * itself, without the role bindings that a caller over the mesh needs, such as to write the first roles.
 *
 * Thread-safe.
 *
 * @property configuration how the control plane keeps the registry.
 * @since 1.0.0
 */
public class Registry internal constructor(
    public val configuration: ControlPlaneConfiguration,
    private val parts: Parts,
    private val leadership: Leadership,
) {
    /**
     * Whether this instance of the control plane holds the mutex of etcd that lets it run the endpoint controller
     * right now. It turns false the moment the session of the mutex ends; another instance may then take over.
     *
     * @since 1.0.0
     */
    public val isLeading: Boolean get() = leadership.isLeading

    /**
     * Writes a role, created without a resource version or replacing exactly the one it names.
     *
     * @param role the role.
     * @return the role as written, or why it was refused.
     * @since 1.0.0
     */
    public suspend fun put(role: ControlPlaneRole): Outcome<ControlPlaneRole, ControlPlaneFailure> = parts.roles.put(
        role,
    )

    /**
     * Writes a role binding, created without a resource version or replacing exactly the one it names.
     *
     * @param binding the role binding.
     * @return the role binding as written, or why it was refused.
     * @since 1.0.0
     */
    public suspend fun put(binding: ControlPlaneRoleBinding): Outcome<ControlPlaneRoleBinding, ControlPlaneFailure> =
        parts.roleBindings.put(binding)

    /**
     * Writes an access policy, created without a resource version or replacing exactly the one it names.
     *
     * @param policy the access policy.
     * @return the access policy as written, or why it was refused.
     * @since 1.0.0
     */
    public suspend fun put(policy: ControlPlaneAccessPolicy): Outcome<ControlPlaneAccessPolicy, ControlPlaneFailure> =
        parts.accessPolicies.put(policy)

    /**
     * Returns the endpoint slices of [service], of this cell and of the cells it imports from, in the order of their
     * names.
     *
     * @param service the name of the service.
     * @return the slices, empty when no instance of [service] is known, or why they could not be read.
     * @since 1.0.0
     */
    public suspend fun endpoints(service: String): Outcome<List<ControlPlaneEndpointSlice>, ControlPlaneFailure> =
        parts.endpointSlices.list().map { listed ->
            listed.items.filter { slice -> slice.service == service }.sortedBy { slice -> slice.metadata.name }
        }

    /**
     * Returns every registered instance.
     *
     * @return the instances, or why they could not be read.
     * @since 1.0.0
     */
    public suspend fun instances(): Outcome<List<ControlPlaneInstance>, ControlPlaneFailure> =
        parts.instances.list().map { listed -> listed.items }

    override fun toString(): String = "Registry($configuration)"
}
