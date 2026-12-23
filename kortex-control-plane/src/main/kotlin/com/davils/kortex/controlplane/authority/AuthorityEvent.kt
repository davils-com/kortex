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
