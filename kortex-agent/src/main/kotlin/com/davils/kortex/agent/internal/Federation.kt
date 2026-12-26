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

package com.davils.kortex.agent.internal

import com.davils.kore.core.failure.isolated
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.network.api.controlplane.model.ControlPlaneTrustBundle
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.spiffe.TrustDomain
import com.davils.krypt.x509.Certificate
import com.davils.krypt.x509.Certificates
import com.davils.krypt.x509.path.TrustAnchor

internal fun peersOf(
    crypto: Crypto,
    bundles: Collection<ControlPlaneTrustBundle>,
): Map<TrustDomain, List<Certificate>> {
    val certificates = Certificates(crypto)
    val read = bundles.mapNotNull { bundle ->
        val domain = TrustDomain.parse(bundle.trustDomain).getOrNull()
        val authorities = bundle.certificates.mapNotNull { text -> certificates.singleOf(text) }
        domain?.takeIf { authorities.size == bundle.certificates.size }?.let { found -> found to authorities }
    }
    return read.toMap()
}

internal fun regionsOf(bundles: Collection<ControlPlaneTrustBundle>): Map<String, Set<String>> {
    val placed = bundles.mapNotNull { bundle -> bundle.region?.let { region -> region to bundle.cell } }
    return placed
        .groupBy(keySelector = { pair -> pair.first }, valueTransform = { pair -> pair.second })
        .mapValues { (_, cells) -> cells.toSet() }
}

internal fun cellsOf(bundles: Collection<ControlPlaneTrustBundle>): Map<TrustDomain, String> {
    val read = bundles.mapNotNull { bundle ->
        val domain = TrustDomain.parse(bundle.trustDomain).getOrNull()
        domain?.let { found -> found to bundle.cell }
    }
    return read.toMap()
}

private fun Certificates.singleOf(text: String): Certificate? {
    val decoded = decodePem(text).getOrNull()
    val authority = decoded?.singleOrNull()
    return authority?.takeIf { found -> isolated { TrustAnchor.of(found) }.isSuccess }
}
