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

package com.davils.kortex.controlplane.authority.fixture

import com.davils.kortex.controlplane.authority.ownIdentity
import com.davils.krypt.authority.CertificateAuthority
import com.davils.krypt.core.algorithm.KeyType
import com.davils.krypt.keystore.Identity
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.primitive.signature.Signer
import com.davils.krypt.spiffe.SpiffeId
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
import com.davils.krypt.x509.name.distinguishedName
import com.davils.krypt.x509.path.TrustAnchor
import kotlin.time.Duration.Companion.days

internal const val TRUST_DOMAIN: String = "kortex.test"
internal const val AUTHORITY: String = "authority"
internal const val LOOPBACK: String = "127.0.0.1"

private const val ROOT_DAYS: Int = 30
private val protocols: List<String> = listOf("h2", "http/1.1")

internal class TestAuthority private constructor(
    val crypto: Crypto,
    val root: Certificate,
    val signer: Signer,
    val own: Identity,
) {
    val trustDomain: TrustDomain = TrustDomain.of(TRUST_DOMAIN)

    private val bundles: BundleSet = BundleSet(
        listOf(TrustBundle(trustDomain = trustDomain, x509Authorities = listOf(root))),
    )

    fun idOf(service: String): SpiffeId = trustDomain.idOf("service", service)

    fun meshServer(): TlsContext = context(TlsRole.Server, own) {
        clientAuthentication = ClientAuthentication.Required
        authorizer = SpiffeAuthorizer.trustDomains(bundles, trustDomain)
    }

    fun bootstrapServer(): TlsContext = context(
        TlsRole.Server,
        own,
    ) { clientAuthentication = ClientAuthentication.None }

    fun meshClient(identity: Identity, peer: String = AUTHORITY): TlsContext = context(TlsRole.Client, identity) {
        isHostnameVerified = false
        authorizer = SpiffeAuthorizer.ids(bundles, idOf(peer))
    }

    private fun context(role: TlsRole, identity: Identity, configure: TlsConfigurationBuilder.() -> Unit): TlsContext {
        val configuration = tls(role, crypto) {
            trust {
                anchors = listOf(TrustAnchor.of(root))
                revocation = RevocationMode.Off
            }
            identities = listOf(identity)
            applicationProtocols = protocols
            configure()
        }
        return TlsContext(configuration)
    }

    companion object {
        suspend fun create(name: String = "kortex-test-authority"): TestAuthority {
            val crypto = Crypto()
            val pair = crypto.keys.generate(KeyType.P256)
            val signer = crypto.signatures.signer(pair.privateKey)
            val root = CertificateAuthority.createRoot(
                crypto = crypto,
                signer = signer,
                subject = distinguishedName { commonName(name) },
                validity = ROOT_DAYS.days,
            )
            val subject = TrustDomain.of(TRUST_DOMAIN).idOf("service", AUTHORITY)
            val own = ownIdentity(crypto = crypto, certificate = root, signer = signer, subject = subject)
            return TestAuthority(crypto = crypto, root = root, signer = signer, own = own)
        }
    }
}
