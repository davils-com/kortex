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

@file:OptIn(ExperimentalAtomicApi::class)

package com.davils.kortex.agent

import com.davils.kortex.agent.internal.Anchored
import com.davils.kortex.agent.internal.Fresh
import com.davils.kortex.agent.internal.MeshContexts
import com.davils.kortex.agent.internal.anchoredAfter
import com.davils.kortex.network.enrollment.Enrolled
import com.davils.kortex.network.enrollment.TrustAnchors
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.spiffe.SpiffeId
import com.davils.krypt.spiffe.TrustDomain
import com.davils.krypt.spiffe.source.BundleSource
import com.davils.krypt.tls.TlsContext
import com.davils.krypt.tls.peer.SpiffeAuthorizer
import com.davils.krypt.x509.Certificate
import com.davils.krypt.x509.path.TrustAnchor
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.withLock

/**
 * The certificate of a service on the mesh with the TLS contexts of krypt that use it: [server] for the mesh listener
 * and [client] for the clients. Both trust only the anchors of the enrollment, without the trust store of the JDK, and
 * accept every peer of the trust domain by its SPIFFE id; the access policies decide which of them may call.
 *
 * The [Agent] renews the certificate before it expires and hands the new one to both contexts, without a restart and
 * without dropping a connection. The anchors that come with a renewal, and those the agent reads from the authority,
 * replace the anchors of both contexts and the bundle their peers are checked against, so that the authority of a mesh
 * can rotate its certificate. Anchors are taken only when there are one to eight of them and their version is at
 * least the highest seen and at most [AgentBuilder.MAX_SEQUENCE_STEP] above it, so that no version locks out every
 * later one; anchors read without a new certificate must also keep one of the anchors in use. The anchors of a new
 * enrollment through [AgentBuilder.recovery] are taken whatever their version. Neither context checks revocation: the
 * certificates of the mesh live briefly.
 *
 * A new certificate replaces the one in use only when it names the same SPIFFE id, is valid by the clock of the
 * service and a handshake with it leads to one of the anchors that came with it; one that is not valid yet is held
 * until it is. The [client] refuses the control plane and the authority of a federated mesh, because only those of
 * the own [trustDomain] decide about the service.
 *
 * @property trustDomain the trust domain of the mesh.
 * @property server the context of the mesh listener, which requires the certificate of the caller.
 * @property client the context of the clients, which reach the mesh endpoints of other services.
 * @since 1.0.0
 */
public class MeshCredentials private constructor(
    public val trustDomain: TrustDomain,
    public val server: TlsContext,
    public val client: TlsContext,
    enrolled: Enrolled,
    private val trust: AtomicReference<Anchored>,
) {
    private val held: AtomicReference<Enrolled> = AtomicReference(enrolled)

    private val lock: ReentrantLock = ReentrantLock()

    /**
     * The certificate the contexts present now, with its key.
     *
     * @since 1.0.0
     */
    public val current: Enrolled get() = held.load()

    /**
     * The SPIFFE id of the service, such as `spiffe://prod.example/service/orders`.
     *
     * @since 1.0.0
     */
    public val subject: SpiffeId get() = held.load().subject

    internal val sequence: Long get() = trust.load().sequence

    internal val peers: Set<TrustDomain> get() = trust.load().peers.keys

    internal fun anchorsWith(fresh: Fresh): List<Certificate> = anchoredAfter(trust.load(), fresh).anchors

    internal fun rotate(fresh: Fresh) {
        lock.withLock {
            val next = anchoredAfter(trust.load(), fresh)
            val anchors = next.trusted.map(TrustAnchor::of)
            val identities = listOf(fresh.enrolled.identity)
            server.rotate(identities = identities, anchors = anchors)
            client.rotate(identities = identities, anchors = anchors)
            trust.store(next)
            held.store(fresh.enrolled)
        }
    }

    internal fun refresh(offered: TrustAnchors): Boolean {
        lock.withLock {
            val current = trust.load()
            val next = anchoredAfter(
                current = current,
                offered = offered.anchors,
                sequence = offered.sequence,
                isOverlapRequired = true,
            )
            if (next !== current) rotated(next)
            return next !== current
        }
    }

    internal fun decideBy(services: Set<String>) {
        lock.withLock { trust.store(trust.load().decidedBy(services)) }
    }

    internal fun federate(peers: Map<TrustDomain, List<Certificate>>) {
        lock.withLock { rotated(trust.load().federated(peers)) }
    }

    private fun rotated(next: Anchored) {
        val anchors = next.trusted.map(TrustAnchor::of)
        server.rotate(anchors = anchors)
        client.rotate(anchors = anchors)
        trust.store(next)
    }

    override fun toString(): String = "MeshCredentials($subject, until=${current.identity.certificate.notAfter})"

    /**
     * Makes the credentials of a service.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * Makes the credentials of a service from its enrollment with the authority of the mesh.
         *
         * @param crypto the primitives of krypt.
         * @param enrolled the certificate with its key and the anchors of the mesh, such as from `enroll`.
         * @return the credentials, whose contexts present the certificate of [enrolled].
         * @since 1.0.0
         */
        public fun of(crypto: Crypto, enrolled: Enrolled): MeshCredentials {
            val trustDomain = enrolled.subject.trustDomain
            val trust = AtomicReference(Anchored.of(trustDomain, enrolled.anchors, enrolled.sequence))
            val source = BundleSource { domain -> trust.load().bundles[domain] }
            val contexts = MeshContexts(crypto = crypto, identity = enrolled.identity, trusted = enrolled.anchors)
            return MeshCredentials(
                trustDomain = trustDomain,
                server = contexts.server(SpiffeAuthorizer.matching(source) { id -> trust.load().trusts(id) }),
                client = contexts.client(SpiffeAuthorizer.matching(source) { id -> trust.load().reaches(id) }),
                enrolled = enrolled,
                trust = trust,
            )
        }
    }
}
