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

import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.controlplane.ControlPlaneEvent
import com.davils.kortex.controlplane.fixture.OPERATOR
import com.davils.kortex.controlplane.fixture.ORDERS
import com.davils.kortex.controlplane.fixture.TRUST_DOMAIN
import com.davils.kortex.controlplane.fixture.awaitThat
import com.davils.kortex.controlplane.internal.api.Parts
import com.davils.kortex.controlplane.internal.api.Placing
import com.davils.kortex.controlplane.internal.controller.Slicing
import com.davils.kortex.controlplane.internal.federation.BundleCheck
import com.davils.kortex.fixture.etcd.BrokenEtcd
import com.davils.kortex.fixture.etcd.withClient
import com.davils.kortex.fixture.etcd.withMemoryEtcd
import com.davils.kortex.fixture.pki.TestFederation
import com.davils.kortex.fixture.pki.TestPki
import com.davils.kortex.network.api.controlplane.model.ControlPlaneConditions
import com.davils.kortex.network.api.controlplane.model.ControlPlaneEndpointSlice
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMeshEndpoint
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
private const val PEER_HOST: String = "10.0.1.1"
private const val PEER_PORT: Int = 8_444
internal const val AUTHORITY: String = "authority"

internal fun importedName(index: Int, service: String = ORDERS, cell: String = PEER_CELL): String =
    Slicing.importedNameOf(cell = cell, service = service, index = index)

internal fun peeringOf(
    imports: List<String> = listOf(ORDERS),
    exports: List<String>? = listOf(ORDERS),
    ttlSeconds: Int? = null,
    cell: String = PEER_CELL,
): ControlPlanePeering = ControlPlanePeering(
    metadata = ControlPlaneMetadata(name = cell),
    cell = cell,
    trustDomain = "$cell.test",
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
            mesh = ControlPlaneMeshEndpoint(host = PEER_HOST, port = PEER_PORT),
            conditions = ControlPlaneConditions(serving = true, stale = false),
        )
    },
)

internal suspend fun Parts.peered(vararg peerings: ControlPlanePeering) {
    val put = peerings.map { peering -> checkNotNull(this.peerings.put(peering).getOrNull()) }
    awaitThat {
        peeringCache.snapshot.items.values
            .containsAll(put)
    }
}

internal suspend fun Parts.importedSlices(): List<ControlPlaneEndpointSlice> {
    val listed = checkNotNull(endpointSlices.list().getOrNull())
    return listed.items
}

internal suspend fun Parts.importedNames(): List<String> = importedSlices().map { slice -> slice.metadata.name }

internal suspend fun Parts.storedBundle(cell: String = PEER_CELL): ControlPlaneTrustBundle? {
    val held = trustBundles.get(cell)
    return held.getOrNull()?.resource
}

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
            val caches = listOf(parts.peeringCache, parts.bundleCache, parts.sliceCache)
            val running = caches.map { cache -> launch { cache.run() } }
            try {
                awaitThat { caches.all { cache -> cache.isSynced } }
                block(parts, broken)
            } finally {
                withContext(NonCancellable) { running.forEach { job -> job.cancelAndJoin() } }
            }
        }
    }
}
