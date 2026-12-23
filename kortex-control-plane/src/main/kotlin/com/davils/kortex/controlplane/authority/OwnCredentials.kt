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

package com.davils.kortex.controlplane.authority

import com.davils.kortex.controlplane.authority.internal.issuance.OwnContexts
import com.davils.kortex.controlplane.authority.internal.issuance.OwnIssuance
import com.davils.krypt.keystore.Identity
import com.davils.krypt.spiffe.SpiffeId
import com.davils.krypt.tls.TlsContext
import com.davils.krypt.x509.Certificate
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi

/**
 * The certificate of a member of the control plane that holds the signer of the authority, with the TLS contexts of
 * krypt that use it: [mesh] for the mesh listener, [bootstrap] for the bootstrap listener and [client] for the
 * clients. Made by [ownCredentials] before the addon [Authority] runs and handed to [AuthorityBuilder.own], which
 * records the certificate and renews it before it expires, in all three contexts at once, without a restart and
 * without dropping a connection.
 *
 * The contexts trust only the anchors of the authority, without the trust store of the JDK, and check no revocation,
 * since the certificates of the mesh live briefly. [mesh] requires the certificate of the caller and [client] that of
 * the called service, both from a trust domain that was named; [bootstrap] asks for no certificate.
 *
 * Thread-safe.
 *
 * @property subject the SPIFFE id of the member, such as `spiffe://prod.example/service/authority`.
 * @property issuance issues the next certificate.
 * @param contexts the TLS contexts.
 * @param identity the first certificate with its key.
 * @since 1.0.0
 */
public class OwnCredentials internal constructor(
    public val subject: SpiffeId,
    internal val issuance: OwnIssuance,
    private val contexts: OwnContexts,
    identity: Identity,
) {
    private val held: AtomicReference<Identity> = AtomicReference(identity)

    /**
     * The context of the mesh listener.
     *
     * @since 1.0.0
     */
    public val mesh: TlsContext get() = contexts.mesh

    /**
     * The context of the bootstrap listener.
     *
     * @since 1.0.0
     */
    public val bootstrap: TlsContext get() = contexts.bootstrap

    /**
     * The context of the clients.
     *
     * @since 1.0.0
     */
    public val client: TlsContext get() = contexts.client

    /**
     * The certificate the contexts present now.
     *
     * @since 1.0.0
     */
    public val certificate: Certificate get() = held.load().certificate

    internal fun rotate(identity: Identity) {
        contexts.rotate(identity)
        held.store(identity)
    }

    override fun toString(): String = "OwnCredentials($subject, until=${certificate.notAfter})"
}
