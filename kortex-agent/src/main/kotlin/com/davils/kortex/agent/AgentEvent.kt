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

package com.davils.kortex.agent

import com.davils.konfetti.core.Event
import com.davils.konfetti.core.TopicKey
import com.davils.kortex.network.enrollment.EnrollmentFailure
import kotlin.time.Duration
import kotlin.time.Instant

/**
 * What happens to the certificate and the registration of a service on the mesh, published by the [Agent] on [TOPIC]
 * of the event bus of the service. An event names times and failures only, never a key or a certificate.
 *
 * @since 1.0.0
 */
public sealed interface AgentEvent : Event {
    /**
     * The certificate was renewed.
     *
     * @property notAfter when the new certificate expires.
     * @since 1.0.0
     */
    public class CertificateRenewed internal constructor(public val notAfter: Instant) : AgentEvent {
        override fun toString(): String = "CertificateRenewed(notAfter=$notAfter)"
    }

    /**
     * An attempt to renew the certificate failed; the agent tries again after a pause that grows with [attempt].
     *
     * @property failure why the attempt failed.
     * @property attempt how many attempts failed since the last renewal, a refusal counting as many.
     * @property remaining how long the certificate in use is still valid, zero once it expired.
     * @since 1.0.0
     */
    public class CertificateRenewalFailed internal constructor(
        public val failure: EnrollmentFailure,
        public val attempt: Int,
        public val remaining: Duration,
    ) : AgentEvent {
        override fun toString(): String =
            "CertificateRenewalFailed($failure, attempt=$attempt, remaining=${remaining.coerceAtLeast(Duration.ZERO)})"
    }

    /**
     * The certificate expired before it could be renewed; calls on the mesh fail until a renewal succeeds.
     *
     * @property notAfter when the certificate expired.
     * @since 1.0.0
     */
    public class CertificateExpired internal constructor(public val notAfter: Instant) : AgentEvent {
        override fun toString(): String = "CertificateExpired(notAfter=$notAfter)"
    }

    /**
     * The control plane has not confirmed the instance of this service for three heartbeats; the agent keeps trying,
     * and the service keeps serving with what it knows.
     *
     * @property instance the name of the instance.
     * @since 1.0.0
     */
    public class RegistrationLost internal constructor(public val instance: String) : AgentEvent {
        override fun toString(): String = "RegistrationLost($instance)"
    }

    /**
     * The control plane confirms the instance of this service again after it was lost.
     *
     * @property instance the name of the instance.
     * @since 1.0.0
     */
    public class RegistrationRestored internal constructor(public val instance: String) : AgentEvent {
        override fun toString(): String = "RegistrationRestored($instance)"
    }

    /**
     * The control plane ordered the instance of this service to stop in an orderly way; the agent starts the shutdown
     * of the service, which takes the instance off the mesh first and then ends the calls it serves.
     *
     * @property instance the name of the instance.
     * @since 1.0.0
     */
    public class DrainOrdered internal constructor(public val instance: String) : AgentEvent {
        override fun toString(): String = "DrainOrdered($instance)"
    }

    /**
     * The topic of the events.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The topic the agent publishes on.
         *
         * @since 1.0.0
         */
        public val TOPIC: TopicKey<AgentEvent> = TopicKey("kortex.agent")
    }
}
