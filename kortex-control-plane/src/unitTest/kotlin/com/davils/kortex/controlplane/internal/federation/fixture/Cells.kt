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

package com.davils.kortex.controlplane.internal.federation.fixture

import com.davils.kortex.controlplane.ControlPlaneEvent
import com.davils.kortex.controlplane.fixture.OPERATOR
import com.davils.kortex.controlplane.fixture.ORDERS
import com.davils.kortex.controlplane.fixture.TRUST_DOMAIN
import com.davils.kortex.controlplane.fixture.awaitThat
import com.davils.kortex.controlplane.internal.api.Parts
import com.davils.kortex.controlplane.internal.api.Placing
import com.davils.kortex.controlplane.internal.federation.BundleCheck
import com.davils.kortex.fixture.etcd.BrokenEtcd
import com.davils.kortex.fixture.etcd.withClient
import com.davils.kortex.fixture.etcd.withMemoryEtcd
import com.davils.kortex.fixture.pki.TestFederation
import com.davils.kortex.fixture.pki.TestPki
import com.davils.kortex.network.api.controlplane.model.ControlPlaneConditions
import com.davils.kortex.network.api.controlplane.model.ControlPlaneEndpointSlice
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMetadata
import com.davils.kortex.network.api.controlplane.model.ControlPlaneOrigin
import com.davils.kortex.network.api.controlplane.model.ControlPlanePeering
import com.davils.kortex.network.api.controlplane.model.ControlPlaneSliceEndpoint
import com.davils.kortex.network.api.controlplane.model.ControlPlaneTrustBundle
import com.davils.krypt.spiffe.TrustDomain
import com.davils.krypt.x509.Certificates
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.seconds

internal const val OWN_CELL: String = "default"
internal const val PEER_CELL: String = "cell-b"
internal const val PEER_DOMAIN: String = "cell-b.test"
internal const val PEER_CONTROL_PLANE: String = "spiffe://cell-b.test/service/control-plane"
internal const val CONTROL_PLANE: String = "control-plane"
internal const val AUTHORITY: String = "authority"

internal fun peeringOf(
    imports: List<String> = listOf(ORDERS),
    exports: List<String>? = listOf(ORDERS),
    ttlSeconds: Int? = null,
): ControlPlanePeering = ControlPlanePeering(
    metadata = ControlPlaneMetadata(name = PEER_CELL),
    cell = PEER_CELL,
    trustDomain = PEER_DOMAIN,
    authority = AUTHORITY,
    controlPlane = CONTROL_PLANE,
    imports = imports,
    exports = exports,
    importTtlSeconds = ttlSeconds,
)

internal fun TestFederation.bundleOf(
    cell: TestPki,
    sequence: Long,
    trustDomain: String = cell.trustDomain.name,
): ControlPlaneTrustBundle = ControlPlaneTrustBundle(
    metadata = ControlPlaneMetadata(name = PEER_CELL),
    cell = PEER_CELL,
    trustDomain = trustDomain,
    certificates = listOf(Certificates(crypto).encodePem(cell.certificate)),
    sequence = sequence,
)

internal fun sliceOf(
    name: String,
    service: String = ORDERS,
    cell: String = PEER_CELL,
    instances: List<String> = listOf(name),
): ControlPlaneEndpointSlice = ControlPlaneEndpointSlice(
    metadata = ControlPlaneMetadata(name = name),
    service = service,
    origin = ControlPlaneOrigin(cell = cell, region = cell),
    endpoints = instances.map { instance ->
        ControlPlaneSliceEndpoint(
            instance = instance,
            conditions = ControlPlaneConditions(serving = true, stale = false),
        )
    },
)

internal suspend fun <R> withFederatedParts(
    federation: TestFederation?,
    report: (ControlPlaneEvent) -> Unit = {},
    block: suspend (Parts, BrokenEtcd) -> R,
): R = withMemoryEtcd { etcd ->
    etcd.withClient { broken ->
        val own = TrustDomain.of(TRUST_DOMAIN)
        val check = federation?.let { found ->
            BundleCheck(crypto = found.crypto, roots = listOf(found.certificate), own = own)
        }
        val parts = Parts(
            client = broken,
            trustDomain = own,
            admins = setOf(OPERATOR),
            instanceTtl = 10.seconds,
            locality = Placing(cell = OWN_CELL, region = OWN_CELL, zones = emptySet()),
            federation = check,
            report = report,
        )
        coroutineScope {
            val running = launch { parts.peeringCache.run() }
            try {
                awaitThat { parts.peeringCache.isSynced }
                block(parts, broken)
            } finally {
                withContext(NonCancellable) { running.cancelAndJoin() }
            }
        }
    }
}
