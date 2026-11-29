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

package com.davils.kortex.controlplane.internal.registry

import com.davils.kortex.controlplane.api.model.ControlPlaneAccessPolicy
import com.davils.kortex.controlplane.api.model.ControlPlaneEndpointSlice
import com.davils.kortex.controlplane.api.model.ControlPlaneInstance
import com.davils.kortex.controlplane.api.model.ControlPlaneKind
import com.davils.kortex.controlplane.api.model.ControlPlaneRole
import com.davils.kortex.controlplane.api.model.ControlPlaneRoleBinding

internal object Kinds {
    val instances: Kind<ControlPlaneInstance> = Kind(
        name = ControlPlaneKind.INSTANCES,
        serializer = ControlPlaneInstance.serializer(),
        nameOf = { resource -> resource.metadata.name },
        versionOf = { resource -> resource.metadata.resourceVersion },
        versioned = { resource, version ->
            resource.copy(
                metadata = resource.metadata.copy(resourceVersion = version),
            )
        },
    )

    val endpointSlices: Kind<ControlPlaneEndpointSlice> = Kind(
        name = ControlPlaneKind.ENDPOINTSLICES,
        serializer = ControlPlaneEndpointSlice.serializer(),
        nameOf = { resource -> resource.metadata.name },
        versionOf = { resource -> resource.metadata.resourceVersion },
        versioned = { resource, version ->
            resource.copy(
                metadata = resource.metadata.copy(resourceVersion = version),
            )
        },
    )

    val roles: Kind<ControlPlaneRole> = Kind(
        name = ControlPlaneKind.ROLES,
        serializer = ControlPlaneRole.serializer(),
        nameOf = { resource -> resource.metadata.name },
        versionOf = { resource -> resource.metadata.resourceVersion },
        versioned = { resource, version ->
            resource.copy(
                metadata = resource.metadata.copy(resourceVersion = version),
            )
        },
    )

    val roleBindings: Kind<ControlPlaneRoleBinding> = Kind(
        name = ControlPlaneKind.ROLEBINDINGS,
        serializer = ControlPlaneRoleBinding.serializer(),
        nameOf = { resource -> resource.metadata.name },
        versionOf = { resource -> resource.metadata.resourceVersion },
        versioned = { resource, version ->
            resource.copy(
                metadata = resource.metadata.copy(resourceVersion = version),
            )
        },
    )

    val accessPolicies: Kind<ControlPlaneAccessPolicy> = Kind(
        name = ControlPlaneKind.ACCESSPOLICIES,
        serializer = ControlPlaneAccessPolicy.serializer(),
        nameOf = { resource -> resource.metadata.name },
        versionOf = { resource -> resource.metadata.resourceVersion },
        versioned = { resource, version ->
            resource.copy(
                metadata = resource.metadata.copy(resourceVersion = version),
            )
        },
    )
}
