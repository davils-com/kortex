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
import com.davils.kortex.agent.internal.anchoredAfter
import com.davils.kortex.network.enrollment.Enrolled
import com.davils.kortex.network.enrollment.TrustAnchors
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.spiffe.SpiffeId
import com.davils.krypt.spiffe.TrustDomain
import com.davils.krypt.spiffe.source.BundleSource
import com.davils.krypt.tls.ClientAuthentication
import com.davils.krypt.tls.TlsConfigurationBuilder
import com.davils.krypt.tls.TlsContext
import com.davils.krypt.tls.TlsRole
import com.davils.krypt.tls.peer.SpiffeAuthorizer
import com.davils.krypt.tls.tls
import com.davils.krypt.tls.trust.RevocationMode
import com.davils.krypt.x509.Certificate
import com.davils.krypt.x509.path.TrustAnchor
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

private val SESSION_TIMEOUT: Duration = 10.minutes
private val protocols: List<String> = listOf("h2", "http/1.1")

/**
 * The certificate of a service on the mesh with the TLS contexts of krypt that use it: [server] for the mesh listener
 * and [client] for the clients. Both trust only the anchors of the enrollment, without the trust store of the JDK, and
 * accept every peer of the trust domain by its SPIFFE id; the access policies decide which of them may call.
 *
 * The [Agent] renews the certificate before it expires and hands the new one to both contexts, without a restart and
 * without dropping a connection. The anchors that come with a renewal, and those the agent reads from the authority,
 * replace the anchors of both contexts and the bundle their peers are checked against, so that the authority of a mesh
 * can rotate its certificate. Anchors are taken only when there are one to eight of them and their version is at
 * least the highest seen; anchors read without a new certificate must also keep one of the anchors in use. Neither
 * context checks revocation: the certificates of the mesh live briefly.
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

    internal fun rotate(enrolled: Enrolled) {
        val current = trust.load()
        val next = anchoredAfter(
            current = current,
            trustDomain = trustDomain,
            offered = enrolled.anchors,
            sequence = enrolled.sequence,
            isOverlapRequired = false,
        )
        val anchors = next.trusted.map(TrustAnchor::of)
        val identities = listOf(enrolled.identity)
        server.rotate(identities = identities, anchors = anchors)
        client.rotate(identities = identities, anchors = anchors)
        trust.store(next)
        held.store(enrolled)
    }

    internal fun refresh(offered: TrustAnchors) {
        val current = trust.load()
        val next = anchoredAfter(
            current = current,
            trustDomain = trustDomain,
            offered = offered.anchors,
            sequence = offered.sequence,
            isOverlapRequired = true,
        )
        rotated(next)
    }

    internal fun federate(peers: Map<TrustDomain, List<Certificate>>) {
        rotated(trust.load().federated(peers))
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
            val anchors = enrolled.anchors.map(TrustAnchor::of)
            val server = contextOf(crypto = crypto, role = TlsRole.Server, enrolled = enrolled, anchors = anchors) {
                clientAuthentication = ClientAuthentication.Required
                authorizer = SpiffeAuthorizer.matching(source) { id -> trust.load().trusts(id) }
            }
            val client = contextOf(crypto = crypto, role = TlsRole.Client, enrolled = enrolled, anchors = anchors) {
                isHostnameVerified = false
                authorizer = SpiffeAuthorizer.matching(source) { id -> trust.load().trusts(id) }
            }
            return MeshCredentials(
                trustDomain = trustDomain,
                server = server,
                client = client,
                enrolled = enrolled,
                trust = trust,
            )
        }

        private fun contextOf(
            crypto: Crypto,
            role: TlsRole,
            enrolled: Enrolled,
            anchors: List<TrustAnchor>,
            configure: TlsConfigurationBuilder.() -> Unit,
        ): TlsContext {
            val configuration = tls(role, crypto) {
                trust {
                    this.anchors = anchors
                    revocation = RevocationMode.Off
                    isSystemIncluded = false
                }
                identities = listOf(enrolled.identity)
                applicationProtocols = protocols
                sessionTimeout = SESSION_TIMEOUT
                configure()
            }
            return TlsContext(configuration)
        }
    }
}
