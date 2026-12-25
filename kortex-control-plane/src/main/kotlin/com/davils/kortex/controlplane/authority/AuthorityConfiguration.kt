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

package com.davils.kortex.controlplane.authority

import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.controlplane.authority.ViolationCodes.FEDERATION_CONSTRAINT
import com.davils.kortex.controlplane.authority.internal.Material
import com.davils.kortex.controlplane.authority.internal.isFederatedBy
import com.davils.kortex.controlplane.internal.areMembers
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.primitive.signature.Signer
import com.davils.krypt.spiffe.TrustDomain
import com.davils.krypt.x509.Certificate
import kotlin.time.Duration

/**
 * How the addon [Authority] issues, as [AuthorityBuilder] describes it.
 *
 * Immutable. Its `toString` never shows the signer.
 *
 * @param crypto the primitives of krypt the authority issues with.
 * @param certificate the certificate of the authority.
 * @param signer the signer of its key.
 * @property trustDomain the trust domain whose SPIFFE ids the authority issues.
 * @param anchors the authorities the mesh trusts; the certificate of the authority alone when there are none.
 * @property intermediates the authorities between the issuing one and the anchors, handed out with every certificate.
 * @property validity how long an issued X.509-SVID is valid.
 * @property tokenTtl how long a join token lives unless its issuer asks for another time.
 * @property crlInterval how often the elected leader publishes a revocation list.
 * @property crlValidity how long a published revocation list is valid.
 * @property leadership how long the leadership of the revocation lists outlives a leader that stopped answering.
 * @property bundleSequence the version of the anchors.
 * @property federationRoot the offline root of the federation of cells, or `null` for a cell alone.
 * @property recorded the certificates issued before the store existed, recorded as soon as the store takes writes.
 * @property admins the SPIFFE ids that may ask for join tokens over the mesh.
 * @property own the credentials of the service of the authority, which it renews, or `null`.
 * @property maxCertificates how many valid certificates one SPIFFE id holds at most.
 * @since 1.0.0
 */
public class AuthorityConfiguration internal constructor(
    internal val crypto: Crypto?,
    internal val certificate: Certificate?,
    internal val signer: Signer?,
    public val trustDomain: TrustDomain?,
    anchors: List<Certificate>,
    public val intermediates: List<Certificate>,
    public val validity: Duration,
    public val tokenTtl: Duration,
    public val crlInterval: Duration,
    public val crlValidity: Duration,
    public val leadership: Duration,
    public val bundleSequence: Long,
    public val federationRoot: Certificate? = null,
    public val recorded: List<Certificate>,
    public val admins: Set<String> = emptySet(),
    public val own: OwnCredentials? = null,
    public val maxCertificates: Int = AuthorityBuilder.DEFAULT_MAX_CERTIFICATES,
) : Validatable {
    /**
     * The authorities the mesh trusts.
     *
     * @since 1.0.0
     */
    public val anchors: List<Certificate> = anchors.ifEmpty { listOfNotNull(certificate) }

    internal val chain: List<Certificate>
        get() {
            val issuing = listOfNotNull(certificate)
            return issuing.filterNot { found -> anchors.any { anchor -> anchor.encoded == found.encoded } } +
                intermediates
        }

    override fun ValidationScope.validate() {
        if (crypto == null) fail(::crypto, "must name the primitives of krypt", ViolationCodes.MISSING)
        identified()
        val issuing = certificate ?: return fail(
            ::certificate,
            "must name the certificate of the authority",
            ViolationCodes.MISSING,
        )
        if (!issuing.isCa) fail(::certificate, "must be an authority", ViolationCodes.MISMATCH)
        val key = signer?.publicKey
        if (key != issuing.publicKey) fail(::signer, "must hold the key of the certificate", ViolationCodes.MISMATCH)
        val isValidityFitting = validity.isPositive() && validity <= AuthorityBuilder.MAX_VALIDITY
        if (!isValidityFitting) fail(::validity, RANGE, ViolationCodes.OUT_OF_RANGE)
        val isTokenFitting = tokenTtl in AuthorityBuilder.MIN_TOKEN_TTL..AuthorityBuilder.MAX_TOKEN_TTL
        if (!isTokenFitting) fail(::tokenTtl, RANGE, ViolationCodes.OUT_OF_RANGE)
        val isIntervalFitting = crlInterval in AuthorityBuilder.MIN_CRL_INTERVAL..AuthorityBuilder.MAX_CRL_INTERVAL
        if (!isIntervalFitting) fail(::crlInterval, RANGE, ViolationCodes.OUT_OF_RANGE)
        val isListFitting = crlValidity > crlInterval && crlValidity <= AuthorityBuilder.MAX_CRL_VALIDITY
        if (!isListFitting) {
            fail(
                ::crlValidity,
                "must be longer than the interval and within its range",
                ViolationCodes.OUT_OF_RANGE,
            )
        }
        val isLeadershipFitting = leadership in AuthorityBuilder.MIN_LEADERSHIP..AuthorityBuilder.MAX_LEADERSHIP
        if (!isLeadershipFitting) fail(::leadership, RANGE, ViolationCodes.OUT_OF_RANGE)
        if (bundleSequence < 0L) fail(::bundleSequence, "must not be negative", ViolationCodes.OUT_OF_RANGE)
        if (maxCertificates < 1) fail(::maxCertificates, "must be positive", ViolationCodes.OUT_OF_RANGE)
        anchored()
        federated(issuing)
    }

    private fun ValidationScope.anchored() {
        val isBounded = anchors.size <= AuthorityBuilder.MAX_ANCHORS
        if (!isBounded) fail(::anchors, "must be at most ${AuthorityBuilder.MAX_ANCHORS}", ViolationCodes.OUT_OF_RANGE)
    }

    private fun ValidationScope.identified() {
        val domain = trustDomain
            ?: return fail(::trustDomain, "must name a valid trust domain", ViolationCodes.MISSING)
        val areIdentified = areMembers(ids = admins, domain = domain)
        if (!areIdentified) fail(::admins, "must be SPIFFE ids of the trust domain", ViolationCodes.MISMATCH)
        val isOwnMember = own == null || own.subject.trustDomain == domain
        if (!isOwnMember) fail(::own, "must belong to the trust domain", ViolationCodes.MISMATCH)
    }

    private fun ValidationScope.federated(issuing: Certificate) {
        val root = federationRoot ?: return
        if (!isFederatedBy(issuing, root, trustDomain)) {
            fail(::federationRoot, "must have signed the certificate for its trust domain", FEDERATION_CONSTRAINT)
        }
    }

    override fun toString(): String = "AuthorityConfiguration(${trustDomain?.name.orEmpty()}, validity=$validity)"

    internal fun material(): Material = Material(
        crypto = checkNotNull(crypto) { UNVALIDATED },
        certificate = checkNotNull(certificate) { UNVALIDATED },
        signer = checkNotNull(signer) { UNVALIDATED },
        trustDomain = checkNotNull(trustDomain) { UNVALIDATED },
    )

    private companion object {
        private const val RANGE: String = "is out of its range"
        private const val UNVALIDATED: String = "Only a valid description is handed out"
    }
}
