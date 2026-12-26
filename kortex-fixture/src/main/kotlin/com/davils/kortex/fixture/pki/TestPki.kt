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

package com.davils.kortex.fixture.pki

import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.getOrNull
import com.davils.krypt.authority.CertificateAuthority
import com.davils.krypt.authority.IssuanceRequest
import com.davils.krypt.authority.profile.CertificateProfile
import com.davils.krypt.core.algorithm.KeyType
import com.davils.krypt.keystore.Identities
import com.davils.krypt.keystore.Identity
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.primitive.key.PublicKey
import com.davils.krypt.spiffe.SpiffeId
import com.davils.krypt.spiffe.TrustDomain
import com.davils.krypt.spiffe.bundle.BundleSet
import com.davils.krypt.spiffe.bundle.TrustBundle
import com.davils.krypt.tls.TlsConfigurationBuilder
import com.davils.krypt.tls.TlsContext
import com.davils.krypt.tls.TlsRole
import com.davils.krypt.tls.tls
import com.davils.krypt.tls.trust.RevocationMode
import com.davils.krypt.x509.Certificate
import com.davils.krypt.x509.name.DistinguishedName
import com.davils.krypt.x509.name.GeneralName
import com.davils.krypt.x509.name.distinguishedName
import com.davils.krypt.x509.path.TrustAnchor
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours

public class TestPki internal constructor(
    private val authority: CertificateAuthority,
    private val crypto: Crypto,
    public val trustDomain: TrustDomain,
) {
    public val anchor: TrustAnchor get() = TrustAnchor.of(authority.certificate)

    public val certificate: Certificate get() = authority.certificate

    public val bundle: TrustBundle
        get() = TrustBundle(trustDomain = trustDomain, x509Authorities = listOf(authority.certificate))

    public val bundles: BundleSet get() = BundleSet(listOf(bundle))

    public fun idOf(service: String): SpiffeId = trustDomain.idOf(SERVICE_SEGMENT, service)

    public suspend fun svid(service: String, keyType: KeyType = KeyType.P256): Identity {
        val id = idOf(service)
        return issued(
            profile = CertificateProfile.SpiffeSvid,
            subject = distinguishedName { },
            names = listOf(id.toGeneralName()),
            keyType = keyType,
        )
    }

    public suspend fun server(host: String = HOST): Identity {
        val name = GeneralName.IpAddress.parseOrNull(host) ?: GeneralName.Dns(host)
        return issued(
            profile = CertificateProfile.TlsServer,
            subject = distinguishedName { commonName(host) },
            names = listOf(name),
        )
    }

    public suspend fun client(name: String): Identity = issued(
        profile = CertificateProfile.TlsClient,
        subject = distinguishedName { commonName(name) },
        names = listOf(GeneralName.Dns(name)),
    )

    public fun context(
        role: TlsRole,
        identity: Identity? = null,
        isSystemIncluded: Boolean = false,
        trusted: List<TrustAnchor> = listOf(anchor),
        configure: TlsConfigurationBuilder.() -> Unit = {},
    ): TlsContext {
        val configuration = tls(role, crypto) {
            trust {
                anchors = trusted
                revocation = RevocationMode.Off
                this.isSystemIncluded = isSystemIncluded
            }
            identities = listOfNotNull(identity)
            configure()
        }
        return TlsContext(configuration)
    }

    public suspend fun certificateOf(service: String, publicKey: PublicKey): Certificate = signed(
        publicKey = publicKey,
        profile = CertificateProfile.SpiffeSvid,
        subject = distinguishedName { },
        names = listOf(idOf(service).toGeneralName()),
    )

    public suspend fun serverCertificateOf(host: String, publicKey: PublicKey): Certificate = signed(
        publicKey = publicKey,
        profile = CertificateProfile.TlsServer,
        subject = distinguishedName { commonName(host) },
        names = listOf(GeneralName.Dns(host)),
    )

    private suspend fun issued(
        profile: CertificateProfile,
        subject: DistinguishedName,
        names: List<GeneralName>,
        keyType: KeyType = KeyType.P256,
    ): Identity {
        val pair = crypto.keys.generate(keyType)
        val certificate = signed(publicKey = pair.publicKey, profile = profile, subject = subject, names = names)
        val identity = Identities(crypto).of(pair.privateKey, listOf(certificate))
        return checkNotNull(identity.getOrNull()) { "The issued key does not fit its certificate" }
    }

    private suspend fun signed(
        publicKey: PublicKey,
        profile: CertificateProfile,
        subject: DistinguishedName,
        names: List<GeneralName>,
    ): Certificate {
        val request = IssuanceRequest(
            subject = subject,
            publicKey = publicKey,
            profile = profile,
            names = names,
            validity = VALIDITY_HOURS.hours,
        )
        val issuance = authority.issue(request)
        val refusal: Any = issuance.failureOrNull() ?: UNKNOWN_REFUSAL
        return checkNotNull(issuance.getOrNull()) { "The authority refused the request with $refusal" }
    }

    public companion object {
        public const val HOST: String = "localhost"
        public const val TRUST_DOMAIN: String = "kortex.test"
        private const val SERVICE_SEGMENT: String = "service"
        private const val ROOT: String = "kortex-test-root"
        private const val ROOT_DAYS: Int = 30
        private const val VALIDITY_HOURS: Int = 12
        private const val UNKNOWN_REFUSAL: String = "an unknown failure"

        public suspend fun create(trustDomain: String = TRUST_DOMAIN): TestPki {
            val crypto = Crypto()
            val pair = crypto.keys.generate(KeyType.P256)
            val signer = crypto.signatures.signer(pair.privateKey)
            val root = CertificateAuthority.createRoot(
                crypto = crypto,
                signer = signer,
                subject = distinguishedName { commonName(ROOT) },
                validity = ROOT_DAYS.days,
            )
            val authority = CertificateAuthority(
                crypto = crypto,
                certificate = root,
                signer = signer,
                repository = MemoryRepository(),
            )
            return TestPki(authority = authority, crypto = crypto, trustDomain = TrustDomain.of(trustDomain))
        }
    }
}
