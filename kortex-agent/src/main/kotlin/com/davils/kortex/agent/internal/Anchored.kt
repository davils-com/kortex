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

import com.davils.kortex.agent.AgentBuilder
import com.davils.krypt.spiffe.SpiffeId
import com.davils.krypt.spiffe.TrustDomain
import com.davils.krypt.spiffe.bundle.BundleSet
import com.davils.krypt.spiffe.bundle.TrustBundle
import com.davils.krypt.x509.Certificate

internal class Anchored(
    val trustDomain: TrustDomain,
    val anchors: List<Certificate>,
    val sequence: Long,
    val peers: Map<TrustDomain, List<Certificate>> = emptyMap(),
    private val deciding: Set<String> = DECIDING,
) {
    val trusted: List<Certificate> get() = anchors + peers.values.flatten()

    val bundles: BundleSet
        get() {
            val own = TrustBundle(trustDomain = trustDomain, x509Authorities = anchors)
            val federated = peers.map { (domain, authorities) ->
                TrustBundle(
                    trustDomain = domain,
                    x509Authorities = authorities,
                )
            }
            return BundleSet(listOf(own) + federated)
        }

    fun trusts(id: SpiffeId): Boolean = id.trustDomain == trustDomain || id.trustDomain in peers

    fun reaches(id: SpiffeId): Boolean {
        val isDeciding = deciding.any { service -> id == id.trustDomain.idOf(SERVICE_SEGMENT, service) }
        val isForeign = id.trustDomain != trustDomain
        return trusts(id) && !(isForeign && isDeciding)
    }

    fun at(sequence: Long): Anchored = with(sequence = sequence)

    fun with(
        anchors: List<Certificate> = this.anchors,
        sequence: Long = this.sequence,
        peers: Map<TrustDomain, List<Certificate>> = this.peers,
        deciding: Set<String> = this.deciding,
    ): Anchored = Anchored(
        trustDomain = trustDomain,
        anchors = anchors,
        sequence = sequence,
        peers = peers,
        deciding = deciding,
    )

    fun decidedBy(services: Set<String>): Anchored = with(deciding = deciding + services)

    fun federated(offered: Map<TrustDomain, List<Certificate>>): Anchored {
        val foreign = offered.filter { (domain, authorities) ->
            domain != trustDomain && authorities.isNotEmpty() && authorities.size <= MAX_ANCHORS
        }
        val kept = foreign.entries.take(MAX_PEERS).associate { (domain, authorities) -> domain to authorities }
        return with(peers = kept)
    }

    companion object {
        const val MAX_PEERS: Int = 64
        private const val SERVICE_SEGMENT: String = "service"
        private val DECIDING: Set<String> =
            setOf(AgentBuilder.DEFAULT_CONTROL_PLANE, AgentBuilder.DEFAULT_AUTHORITY)

        fun of(trustDomain: TrustDomain, anchors: List<Certificate>, sequence: Long): Anchored =
            Anchored(trustDomain = trustDomain, anchors = anchors, sequence = sequence)
    }
}
