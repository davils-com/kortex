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

package com.davils.kortex.controlplane.fixture

import com.davils.kortex.network.api.controlplane.model.ControlPlaneEndpoint
import com.davils.kortex.network.api.controlplane.model.ControlPlaneInstance
import com.davils.kortex.network.api.controlplane.model.ControlPlaneInstanceSpec
import com.davils.kortex.network.api.controlplane.model.ControlPlaneInstanceStatus
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMeshEndpoint
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMetadata

internal const val LOOPBACK: String = "127.0.0.1"
internal const val CONTROL_PLANE: String = "control-plane"
internal const val ORDERS: String = "orders"
internal const val PAYMENTS: String = "payments"
internal const val OPERATOR: String = "operator"

private const val PORT: Int = 9443

internal fun instanceOf(
    name: String,
    service: String,
    isReady: Boolean = true,
    ttlSeconds: Int? = null,
    host: String = LOOPBACK,
): ControlPlaneInstance = ControlPlaneInstance(
    metadata = ControlPlaneMetadata(name = name),
    spec = ControlPlaneInstanceSpec(
        service = service,
        version = "1.0.0",
        endpoint = ControlPlaneEndpoint(
            instance = name,
            mesh = ControlPlaneMeshEndpoint(host = host, port = PORT),
        ),
    ),
    status = ControlPlaneInstanceStatus(ready = isReady),
    ttlSeconds = ttlSeconds,
)
