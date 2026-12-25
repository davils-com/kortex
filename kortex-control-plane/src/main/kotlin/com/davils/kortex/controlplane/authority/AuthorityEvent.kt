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

import com.davils.konfetti.core.Event
import com.davils.konfetti.core.TopicKey
import com.davils.krypt.spiffe.SpiffeId
import kotlin.time.Duration
import kotlin.time.Instant

/**
 * What the authority of a mesh hands out and how it renews its own certificate, published by [Authority] on [TOPIC]
 * of the event bus of the service, so that it can be audited. An event names identities, times and the public part of
 * a token, never a token, a digest or a key.
 *
 * @since 1.0.0
 */
public sealed interface AuthorityEvent : Event {
    /**
     * A join token was handed out.
     *
     * @property id the public part of the token.
     * @property subject the identity an instance enrolls as with it.
     * @property by the SPIFFE id that asked for it over the mesh, or `null` for the service of the authority itself.
     * @since 1.0.0
     */
    public class JoinTokenCreated internal constructor(
        public val id: String,
        public val subject: SpiffeId,
        public val by: String?,
    ) : AuthorityEvent {
        override fun toString(): String = "JoinTokenCreated($id, $subject, by=${by.orEmpty()})"
    }

    /**
     * A service holds as many valid certificates as [AuthorityBuilder.maxCertificates] allows, so the authority issues
     * no further one for it until one of them expires. Reported once until the service gets a certificate again.
     * @property subject the identity of the service.
     * @property limit how many valid certificates it may hold.
     * @since 1.0.0
     */
    public class CertificateLimitReached internal constructor(
        public val subject: SpiffeId,
        public val limit: Int,
    ) : AuthorityEvent {
        override fun toString(): String = "CertificateLimitReached($subject, limit=$limit)"
    }

    /**
     * This instance of the authority published a revocation list.
     *
     * @property entries how many certificates the list names.
     * @property unreadable how many revocations in etcd could not be read. Such a certificate is listed as revoked now
     *   as long as the key of its entry names it.
     * @property expiresAt until when the list is valid.
     * @since 1.0.0
     */
    public class RevocationListPublished internal constructor(
        public val entries: Int,
        public val unreadable: Int,
        public val expiresAt: Instant,
    ) : AuthorityEvent {
        override fun toString(): String =
            "RevocationListPublished(entries=$entries, unreadable=$unreadable, expiresAt=$expiresAt)"
    }

    /**
     * This instance of the authority could not publish a revocation list. It gives up the leadership, so that another
     * instance publishes one, and tries again after a pause that grows with [attempt]; until one succeeds the list
     * published last stays, which misses every later revocation.
     *
     * @property reason [TIMEOUT], [NOT_ISSUED] or [NOT_WRITTEN].
     * @property attempt how many attempts failed since the last list this instance published.
     * @since 1.0.0
     */
    public class RevocationListFailed internal constructor(
        public val reason: String,
        public val attempt: Int,
    ) : AuthorityEvent {
        override fun toString(): String = "RevocationListFailed($reason, attempt=$attempt)"

        /**
         * Why a revocation list was not published.
         *
         * @since 1.0.0
         */
        public companion object {
            /**
             * The signer or etcd did not answer in time.
             *
             * @since 1.0.0
             */
            public const val TIMEOUT: String = "timeout"

            /**
             * The revocations could not be read, or the list could not be signed or is larger than etcd takes.
             *
             * @since 1.0.0
             */
            public const val NOT_ISSUED: String = "not-issued"

            /**
             * Etcd did not take the list.
             *
             * @since 1.0.0
             */
            public const val NOT_WRITTEN: String = "not-written"
        }
    }

    /**
     * The authority renewed the certificate of its own service.
     *
     * @property notAfter when the new certificate expires.
     * @since 1.0.0
     */
    public class OwnCertificateRenewed internal constructor(public val notAfter: Instant) : AuthorityEvent {
        override fun toString(): String = "OwnCertificateRenewed(notAfter=$notAfter)"
    }

    /**
     * The authority could not renew the certificate of its own service, such as because its signer does not answer;
     * it tries again after a pause that grows with [attempt].
     *
     * @property attempt how many attempts failed since the last renewal.
     * @property remaining how long the certificate in use is still valid, negative once it expired.
     * @since 1.0.0
     */
    public class OwnCertificateRenewalFailed internal constructor(
        public val attempt: Int,
        public val remaining: Duration,
    ) : AuthorityEvent {
        override fun toString(): String =
            "OwnCertificateRenewalFailed(attempt=$attempt, remaining=${remaining.coerceAtLeast(Duration.ZERO)})"
    }

    /**
     * The certificate of the service of the authority expired before it was renewed; no service of the mesh reaches it
     * until a renewal succeeds.
     *
     * @property notAfter when the certificate expired.
     * @since 1.0.0
     */
    public class OwnCertificateExpired internal constructor(public val notAfter: Instant) : AuthorityEvent {
        override fun toString(): String = "OwnCertificateExpired(notAfter=$notAfter)"
    }

    /**
     * The topic of the events.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The topic the authority publishes on.
         *
         * @since 1.0.0
         */
        public val TOPIC: TopicKey<AuthorityEvent> = TopicKey("kortex.authority")
    }
}
