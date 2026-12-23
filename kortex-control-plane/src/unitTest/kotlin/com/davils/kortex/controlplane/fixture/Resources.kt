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

import com.davils.kortex.network.api.controlplane.model.ControlPlaneAccessPolicy
import com.davils.kortex.network.api.controlplane.model.ControlPlaneEndpoint
import com.davils.kortex.network.api.controlplane.model.ControlPlaneFleet
import com.davils.kortex.network.api.controlplane.model.ControlPlaneInstance
import com.davils.kortex.network.api.controlplane.model.ControlPlaneInstanceSpec
import com.davils.kortex.network.api.controlplane.model.ControlPlaneInstanceStatus
import com.davils.kortex.network.api.controlplane.model.ControlPlaneKind
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMetadata
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRole
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRoleBinding
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRule
import com.davils.kortex.network.api.controlplane.model.ControlPlaneVerb

internal const val TRUST_DOMAIN: String = "kortex.test"
internal const val ORDERS: String = "orders"
internal const val PAYMENTS: String = "payments"
internal const val FIRST: String = "first"
internal const val SECOND: String = "second"
internal const val OPERATOR: String = "spiffe://kortex.test/service/operator"
internal const val ORDERS_ID: String = "spiffe://kortex.test/service/orders"
internal const val PAYMENTS_ID: String = "spiffe://kortex.test/service/payments"

internal fun instanceOf(
    name: String,
    service: String = ORDERS,
    isReady: Boolean = true,
    version: Long? = null,
    ttlSeconds: Int? = null,
): ControlPlaneInstance = ControlPlaneInstance(
    metadata = ControlPlaneMetadata(name = name, resourceVersion = version),
    spec = ControlPlaneInstanceSpec(
        service = service,
        version = "1.0.0",
        endpoint = ControlPlaneEndpoint(instance = name),
    ),
    status = ControlPlaneInstanceStatus(ready = isReady),
    ttlSeconds = ttlSeconds,
)

internal fun roleOf(name: String, kind: ControlPlaneKind, verb: ControlPlaneVerb): ControlPlaneRole = ControlPlaneRole(
    metadata = ControlPlaneMetadata(name = name),
    rules = listOf(ControlPlaneRule(kinds = listOf(kind), verbs = listOf(verb))),
)

internal fun bindingOf(name: String, role: String, subject: String): ControlPlaneRoleBinding =
    ControlPlaneRoleBinding(metadata = ControlPlaneMetadata(name = name), role = role, subjects = listOf(subject))

internal fun policyOf(name: String): ControlPlaneAccessPolicy =
    ControlPlaneAccessPolicy(metadata = ControlPlaneMetadata(name = name), target = PAYMENTS, sources = listOf(ORDERS))

internal fun fleetOf(replicas: Int, minReady: Int, service: String = ORDERS): ControlPlaneFleet =
    ControlPlaneFleet(metadata = ControlPlaneMetadata(name = service), replicas = replicas, minReady = minReady)
