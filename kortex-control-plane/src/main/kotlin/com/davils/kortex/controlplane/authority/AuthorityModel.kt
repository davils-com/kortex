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

@file:OptIn(DavilsInternal::class)

package com.davils.kortex.controlplane.authority

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.outcome.getOrNull
import com.davils.kore.core.text.SafeText
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.controlplane.authority.internal.checkAnchors
import com.davils.kortex.controlplane.authority.internal.checkList
import com.davils.kortex.controlplane.internal.areMembers
import com.davils.kortex.core.configuration.DurationText
import com.davils.kortex.core.configuration.isTrustDomain
import com.davils.krypt.spiffe.TrustDomain
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlin.time.Duration

private const val RANGE: String = "must lie within the range of the authority"

/**
 * The section `authority` of the configuration of a service: the certificate of the authority of the mesh, its
 * anchors and intermediates, and the lifetimes of what it issues, turned into the configuration of [Authority] by
 * [AuthoritySection]. The signer stays with the code, such as a key in a hardware security module.
 *
 * ```yaml
 * authority:
 *   trustDomain: prod.example
 *   certificate: authority/ca.pem
 *   anchors: [authority/root.pem]
 *   validity: 12h
 *   admins: [spiffe://prod.example/service/operator]
 * ```
 *
 * Immutable and thread-safe.
 *
 * @property trustDomain the trust domain of the mesh, such as `prod.example`; required.
 * @property certificate the name of the certificate of the authority, whose key the signer holds; required.
 * @param anchorNames the names of the anchors, written as `anchors`.
 * @param intermediateNames the names of the intermediates, written as `intermediates`.
 * @property validity how long an issued certificate is valid.
 * @property tokenTtl how long a join token is valid.
 * @property crlInterval how often the revocation list is published.
 * @property crlValidity how long a revocation list is valid.
 * @property leadership the term of the lead that publishes revocation lists.
 * @property bundleSequence the version of the anchors, raised with every change of them.
 * @param adminIds the SPIFFE ids that may ask for join tokens over the mesh, written as `admins`; none by default.
 * @property maxCertificates how many valid certificates one SPIFFE id holds at most.
 * @since 1.0.0
 */
@Serializable
public class AuthorityModel(
    public val trustDomain: String = "",
    public val certificate: String = "",
    @SerialName("anchors")
    private val anchorNames: List<String> = emptyList(),
    @SerialName("intermediates")
    private val intermediateNames: List<String> = emptyList(),
    @Serializable(with = DurationText::class)
    public val validity: Duration = AuthorityBuilder.DEFAULT_VALIDITY,
    @Serializable(with = DurationText::class)
    public val tokenTtl: Duration = AuthorityBuilder.DEFAULT_TOKEN_TTL,
    @Serializable(with = DurationText::class)
    public val crlInterval: Duration = AuthorityBuilder.DEFAULT_CRL_INTERVAL,
    @Serializable(with = DurationText::class)
    public val crlValidity: Duration = AuthorityBuilder.DEFAULT_CRL_VALIDITY,
    @Serializable(with = DurationText::class)
    public val leadership: Duration = AuthorityBuilder.DEFAULT_LEADERSHIP,
    public val bundleSequence: Long = 0L,
    @SerialName("admins")
    private val adminIds: List<String> = emptyList(),
    public val maxCertificates: Int = AuthorityBuilder.DEFAULT_MAX_CERTIFICATES,
) : Validatable {
    /**
     * The SPIFFE ids that may ask for join tokens over the mesh.
     *
     * @since 1.0.0
     */
    @Transient
    public val admins: List<String> = adminIds.immutableList()

    /**
     * The names of the certificates of the anchors of the mesh.
     *
     * @since 1.0.0
     */
    @Transient
    public val anchors: List<String> = anchorNames.immutableList()

    /**
     * The names of the certificates between the authority and its anchors.
     *
     * @since 1.0.0
     */
    @Transient
    public val intermediates: List<String> = intermediateNames.immutableList()

    private val facts: List<Any?>
        get() = listOf(
            trustDomain,
            certificate,
            anchorNames,
            intermediateNames,
            validity,
            tokenTtl,
            crlInterval,
            crlValidity,
            leadership,
            bundleSequence,
            adminIds,
            maxCertificates,
        )

    /**
     * Requires a trust domain, ids of SPIFFE within it, the certificate of the authority and durations within the
     * ranges of [AuthorityBuilder], a revocation list valid for longer than the time until the next one.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        if (!isTrustDomain(trustDomain)) fail(::trustDomain, "must be a trust domain", ViolationCodes.MISMATCH)
        if (certificate.isBlank()) fail(::certificate, "must name a certificate", ViolationCodes.MISSING)
        val isValid = validity.isPositive() && validity <= AuthorityBuilder.MAX_VALIDITY
        if (!isValid) fail(::validity, RANGE, ViolationCodes.OUT_OF_RANGE)
        val isTokenValid = tokenTtl in AuthorityBuilder.MIN_TOKEN_TTL..AuthorityBuilder.MAX_TOKEN_TTL
        if (!isTokenValid) fail(::tokenTtl, RANGE, ViolationCodes.OUT_OF_RANGE)
        val isPublished = crlInterval in AuthorityBuilder.MIN_CRL_INTERVAL..AuthorityBuilder.MAX_CRL_INTERVAL
        if (!isPublished) fail(::crlInterval, RANGE, ViolationCodes.OUT_OF_RANGE)
        val isLeading = leadership in AuthorityBuilder.MIN_LEADERSHIP..AuthorityBuilder.MAX_LEADERSHIP
        if (!isLeading) fail(::leadership, RANGE, ViolationCodes.OUT_OF_RANGE)
        checkList(validity = ::crlValidity, interval = crlInterval)
        checkAnchors(::anchors)
        val isIdentified = areMembers(ids = admins, domain = TrustDomain.parse(trustDomain).getOrNull())
        if (!isIdentified) fail(::admins, "must be SPIFFE ids of the trust domain", ViolationCodes.MISMATCH)
        if (bundleSequence < 0L) fail(::bundleSequence, "must not be negative", ViolationCodes.OUT_OF_RANGE)
        if (maxCertificates < 1) fail(::maxCertificates, "must be positive", ViolationCodes.OUT_OF_RANGE)
    }

    /**
     * Compares the section.
     *
     * @param other the other object.
     * @return `true` if [other] is the same section.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is AuthorityModel && facts == other.facts

    /**
     * Hashes the section.
     *
     * @return the hash code.
     * @since 1.0.0
     */
    override fun hashCode(): Int = facts.hashCode()

    /**
     * Shows the section.
     *
     * @return the section as text.
     * @since 1.0.0
     */
    override fun toString(): String =
        "AuthorityModel(trustDomain=${SafeText.quoted(trustDomain)}, certificate=${SafeText.quoted(certificate)}, " +
            "anchors=${anchors.size}, intermediates=${intermediates.size}, validity=$validity, tokenTtl=$tokenTtl, " +
            "crlInterval=$crlInterval, crlValidity=$crlValidity, leadership=$leadership)"
}
