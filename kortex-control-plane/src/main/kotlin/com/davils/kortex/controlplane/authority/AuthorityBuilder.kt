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

import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.kore.core.outcome.getOrNull
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.primitive.signature.Signer
import com.davils.krypt.spiffe.TrustDomain
import com.davils.krypt.x509.Certificate
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Describes the authority of a mesh: its certificate, the signer of its key, which stays with the application, and
 * how long what it issues lives.
 *
 * ```
 * install(Authority) {
 *     crypto = primitives
 *     certificate = root
 *     signer = hsm
 *     trustDomain = "prod.example"
 * }
 * ```
 *
 * Not thread-safe: a builder is filled by one caller and sealed by its evaluation, after which every call throws.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class AuthorityBuilder internal constructor() : ValidatingBuilder<AuthorityConfiguration>() {
    private val recorded: MutableList<Certificate> = mutableListOf()
    private val admins: MutableSet<String> = linkedSetOf()

    override val subject: String get() = "authority"

    /**
     * The primitives of krypt the authority checks and issues with.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var crypto: Crypto? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The certificate of the authority, a root or an intermediate.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var certificate: Certificate? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The signer of the key of [certificate], such as one of an HSM; Kortex never sees the key.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var signer: Signer? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The name of the trust domain whose SPIFFE ids the authority issues, such as `prod.example`.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var trustDomain: String = ""
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The authorities the mesh trusts, at most [MAX_ANCHORS]; [certificate] alone by default. [certificate] is one of
     * them or leads to one through [intermediates], or the addon [Authority] does not start.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var anchors: List<Certificate> = emptyList()
        set(value) {
            checkOpen()
            field = value.toList()
        }

    /**
     * The authorities between [certificate] and the [anchors], handed out with every certificate; [certificate]
     * itself is handed out too unless it is an anchor.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var intermediates: List<Certificate> = emptyList()
        set(value) {
            checkOpen()
            field = value.toList()
        }

    /**
     * How long an issued X.509-SVID is valid, more than zero and at most [MAX_VALIDITY]; [DEFAULT_VALIDITY] by
     * default. None outlives [certificate], so one issued near its end is valid for less. A short validity takes the
     * place of revocation on the mesh; a long one lets the mesh outlive an outage of every authority for longer, since
     * an agent renews at half of the validity: twelve hours keep the mesh up through about six hours without an
     * authority.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var validity: Duration = DEFAULT_VALIDITY
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long a join token lives unless its issuer asks otherwise, between [MIN_TOKEN_TTL] and [MAX_TOKEN_TTL];
     * [DEFAULT_TOKEN_TTL] by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var tokenTtl: Duration = DEFAULT_TOKEN_TTL
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How often the elected leader of the authorities publishes a revocation list, between [MIN_CRL_INTERVAL] and
     * [MAX_CRL_INTERVAL]; [DEFAULT_CRL_INTERVAL] by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var crlInterval: Duration = DEFAULT_CRL_INTERVAL
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long a published revocation list is valid, longer than [crlInterval] and at most [MAX_CRL_VALIDITY];
     * [DEFAULT_CRL_VALIDITY] by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var crlValidity: Duration = DEFAULT_CRL_VALIDITY
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long the leadership of the revocation lists outlives a leader that stopped answering, between
     * [MIN_LEADERSHIP] and [MAX_LEADERSHIP]; [DEFAULT_LEADERSHIP] by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var leadership: Duration = DEFAULT_LEADERSHIP
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The version of [anchors], zero or more; zero by default. Raise it with every change of the anchors on every
     * authority of the mesh: an agent takes the anchors of a bundle only when its version is at least the highest it
     * saw, so an authority that was not told of a change cannot take a new anchor away again.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var bundleSequence: Long = 0L
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How many valid certificates the authority keeps for one SPIFFE id, one or more; [DEFAULT_MAX_CERTIFICATES] by
     * default. An instance renews at half of the lifetime, so it holds about two of them at a time, three when it
     * restarts: a service of a thousand instances needs about three thousand. The limit keeps one service from filling
     * etcd, on which the whole mesh depends.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var maxCertificates: Int = DEFAULT_MAX_CERTIFICATES
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The offline root of a federation of cells, or `null` when the mesh is one cell alone; `null` by default. With
     * a root, [certificate] must be the intermediate the root signed for this cell: an authority with a path length
     * of zero whose name constraints permit the URI of [trustDomain] and nothing else, so that a compromised cell
     * cannot speak for another. The configuration refuses any other certificate, and the authority refuses to start
     * when its certificate does not validate against the root.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var federationRoot: Certificate? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The credentials of the service the authority runs in, from [ownCredentials], or `null` when its certificate
     * comes from elsewhere; `null` by default. The authority records their certificate and renews it at half of its
     * lifetime, give or take a tenth, with its own key and also while etcd cannot be reached. The readiness of the
     * service is degraded in the last quarter of the lifetime and fails once the certificate expired.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var own: OwnCredentials? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Names certificates the authority issued before it ran, such as the own identity of a member of the control
     * plane from [ownIdentity]; they are recorded after the authority started, as soon as etcd takes writes, so that
     * they can be revoked. While etcd has no leader or cannot be reached, the authority tries again every
     * [leadership].
     *
     * @param certificates the certificates.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun record(vararg certificates: Certificate) {
        checkOpen()
        recorded += certificates
    }

    /**
     * Names SPIFFE ids of the trust domain that may ask the authority for join tokens over the mesh, such as an
     * operator. Whoever holds such an identity can bring an instance of any service into the mesh; without a call
     * nobody may, and tokens come only from [IssuingAuthority.token].
     *
     * @param ids the SPIFFE ids.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun admin(vararg ids: String) {
        checkOpen()
        admins += ids
    }

    override fun assemble(): AuthorityConfiguration = AuthorityConfiguration(
        crypto = crypto,
        certificate = certificate,
        signer = signer,
        trustDomain = TrustDomain.parse(trustDomain).getOrNull(),
        anchors = anchors,
        intermediates = intermediates,
        validity = validity,
        tokenTtl = tokenTtl,
        crlInterval = crlInterval,
        crlValidity = crlValidity,
        leadership = leadership,
        bundleSequence = bundleSequence,
        federationRoot = federationRoot,
        recorded = recorded.toList(),
        admins = admins.toSet(),
        own = own,
        maxCertificates = maxCertificates,
    )

    /**
     * The defaults and limits of the authority.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * How many valid certificates one SPIFFE id holds at most unless another limit is set.
         * @since 1.0.0
         */
        public const val DEFAULT_MAX_CERTIFICATES: Int = 10_000

        /**
         * How many authorities the mesh trusts at most.
         *
         * @since 1.0.0
         */
        public const val MAX_ANCHORS: Int = 8

        /**
         * The validity of an X.509-SVID unless another is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_VALIDITY: Duration = 12.hours

        /**
         * The longest validity of an X.509-SVID, which the SPIFFE profile of krypt allows.
         *
         * @since 1.0.0
         */
        public val MAX_VALIDITY: Duration = 1.days

        /**
         * The time to live of a join token unless another is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_TOKEN_TTL: Duration = 1.hours

        /**
         * The shortest time to live of a join token.
         *
         * @since 1.0.0
         */
        public val MIN_TOKEN_TTL: Duration = 1.seconds

        /**
         * The longest time to live of a join token.
         *
         * @since 1.0.0
         */
        public val MAX_TOKEN_TTL: Duration = 1.days

        /**
         * The interval of the revocation lists unless another is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_CRL_INTERVAL: Duration = 1.hours

        /**
         * The shortest interval of the revocation lists.
         *
         * @since 1.0.0
         */
        public val MIN_CRL_INTERVAL: Duration = 1.seconds

        /**
         * The longest interval of the revocation lists.
         *
         * @since 1.0.0
         */
        public val MAX_CRL_INTERVAL: Duration = 1.days

        /**
         * The validity of a revocation list unless another is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_CRL_VALIDITY: Duration = 1.days

        /**
         * The longest validity of a revocation list.
         *
         * @since 1.0.0
         */
        public val MAX_CRL_VALIDITY: Duration = 30.days

        /**
         * The leadership of the revocation lists unless another is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_LEADERSHIP: Duration = 10.seconds

        /**
         * The shortest leadership of the revocation lists.
         *
         * @since 1.0.0
         */
        public val MIN_LEADERSHIP: Duration = 2.seconds

        /**
         * The longest leadership of the revocation lists.
         *
         * @since 1.0.0
         */
        public val MAX_LEADERSHIP: Duration = 1.minutes
    }
}
