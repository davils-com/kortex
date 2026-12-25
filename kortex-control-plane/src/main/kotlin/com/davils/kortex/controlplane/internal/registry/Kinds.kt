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

import com.davils.kortex.network.api.controlplane.model.ControlPlaneAccessPolicy
import com.davils.kortex.network.api.controlplane.model.ControlPlaneConfig
import com.davils.kortex.network.api.controlplane.model.ControlPlaneEndpointSlice
import com.davils.kortex.network.api.controlplane.model.ControlPlaneFlag
import com.davils.kortex.network.api.controlplane.model.ControlPlaneFleet
import com.davils.kortex.network.api.controlplane.model.ControlPlaneInstance
import com.davils.kortex.network.api.controlplane.model.ControlPlaneKind
import com.davils.kortex.network.api.controlplane.model.ControlPlanePeering
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRole
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRoleBinding
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRollout
import com.davils.kortex.network.api.controlplane.model.ControlPlaneTrustBundle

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
        labelsOf = { resource -> resource.metadata.labels },
        maxBytes = RegistryLimits.MAX_INSTANCE_BYTES,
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
        labelsOf = { resource -> resource.metadata.labels },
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
        labelsOf = { resource -> resource.metadata.labels },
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
        labelsOf = { resource -> resource.metadata.labels },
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
        labelsOf = { resource -> resource.metadata.labels },
    )

    val fleets: Kind<ControlPlaneFleet> = Kind(
        name = ControlPlaneKind.FLEETS,
        serializer = ControlPlaneFleet.serializer(),
        nameOf = { resource -> resource.metadata.name },
        versionOf = { resource -> resource.metadata.resourceVersion },
        versioned = { resource, version ->
            resource.copy(
                metadata = resource.metadata.copy(resourceVersion = version),
            )
        },
        labelsOf = { resource -> resource.metadata.labels },
    )

    val rollouts: Kind<ControlPlaneRollout> = Kind(
        name = ControlPlaneKind.ROLLOUTS,
        serializer = ControlPlaneRollout.serializer(),
        nameOf = { resource -> resource.metadata.name },
        versionOf = { resource -> resource.metadata.resourceVersion },
        versioned = { resource, version ->
            resource.copy(
                metadata = resource.metadata.copy(resourceVersion = version),
            )
        },
        labelsOf = { resource -> resource.metadata.labels },
    )

    val configs: Kind<ControlPlaneConfig> = Kind(
        name = ControlPlaneKind.CONFIGS,
        serializer = ControlPlaneConfig.serializer(),
        nameOf = { resource -> resource.metadata.name },
        versionOf = { resource -> resource.metadata.resourceVersion },
        versioned = { resource, version ->
            resource.copy(
                metadata = resource.metadata.copy(resourceVersion = version),
            )
        },
        labelsOf = { resource -> resource.metadata.labels },
        ownerOf = { resource -> resource.service },
    )

    val flags: Kind<ControlPlaneFlag> = Kind(
        name = ControlPlaneKind.FLAGS,
        serializer = ControlPlaneFlag.serializer(),
        nameOf = { resource -> resource.metadata.name },
        versionOf = { resource -> resource.metadata.resourceVersion },
        versioned = { resource, version ->
            resource.copy(
                metadata = resource.metadata.copy(resourceVersion = version),
            )
        },
        labelsOf = { resource -> resource.metadata.labels },
        ownerOf = { resource -> resource.service },
    )

    val trustBundles: Kind<ControlPlaneTrustBundle> = Kind(
        name = ControlPlaneKind.TRUSTBUNDLES,
        serializer = ControlPlaneTrustBundle.serializer(),
        nameOf = { resource -> resource.metadata.name },
        versionOf = { resource -> resource.metadata.resourceVersion },
        versioned = { resource, version ->
            resource.copy(
                metadata = resource.metadata.copy(resourceVersion = version),
            )
        },
        labelsOf = { resource -> resource.metadata.labels },
    )

    val peerings: Kind<ControlPlanePeering> = Kind(
        name = ControlPlaneKind.PEERINGS,
        serializer = ControlPlanePeering.serializer(),
        nameOf = { resource -> resource.metadata.name },
        versionOf = { resource -> resource.metadata.resourceVersion },
        versioned = { resource, version ->
            resource.copy(
                metadata = resource.metadata.copy(resourceVersion = version),
            )
        },
        labelsOf = { resource -> resource.metadata.labels },
    )
}
