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

package com.davils.kortex.controlplane.authority.internal.issuance

import com.davils.krypt.keystore.Identity
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.spiffe.TrustDomain
import com.davils.krypt.spiffe.bundle.BundleSet
import com.davils.krypt.spiffe.bundle.TrustBundle
import com.davils.krypt.tls.ClientAuthentication
import com.davils.krypt.tls.TlsConfigurationBuilder
import com.davils.krypt.tls.TlsContext
import com.davils.krypt.tls.TlsRole
import com.davils.krypt.tls.peer.SpiffeAuthorizer
import com.davils.krypt.tls.tls
import com.davils.krypt.tls.trust.RevocationMode
import com.davils.krypt.x509.Certificate
import com.davils.krypt.x509.path.TrustAnchor
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

private val SESSION_TIMEOUT: Duration = 10.minutes
private val protocols: List<String> = listOf("h2", "http/1.1")

internal class OwnContexts(
    private val crypto: Crypto,
    private val anchors: List<Certificate>,
    trustDomains: List<TrustDomain>,
    identity: Identity,
) {
    private val bundles: BundleSet = BundleSet(
        trustDomains.map { domain -> TrustBundle(trustDomain = domain, x509Authorities = anchors) },
    )

    private val peers: SpiffeAuthorizer = SpiffeAuthorizer.matching(bundles) { id -> id.trustDomain in trustDomains }

    val mesh: TlsContext = contextOf(TlsRole.Server, identity) {
        clientAuthentication = ClientAuthentication.Required
        authorizer = peers
    }

    val bootstrap: TlsContext = contextOf(TlsRole.Server, identity) {
        clientAuthentication = ClientAuthentication.None
    }

    val client: TlsContext = contextOf(TlsRole.Client, identity) {
        isHostnameVerified = false
        authorizer = peers
    }

    fun rotate(identity: Identity) {
        listOf(mesh, bootstrap, client).forEach { context -> context.rotate(identities = listOf(identity)) }
    }

    private fun contextOf(
        role: TlsRole,
        identity: Identity,
        configure: TlsConfigurationBuilder.() -> Unit,
    ): TlsContext {
        val trusted = anchors.map(TrustAnchor::of)
        val configuration = tls(role, crypto) {
            trust {
                anchors = trusted
                revocation = RevocationMode.Off
                isSystemIncluded = false
            }
            identities = listOf(identity)
            applicationProtocols = protocols
            sessionTimeout = SESSION_TIMEOUT
            configure()
        }
        return TlsContext(configuration)
    }
}
