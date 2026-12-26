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

package com.davils.kortex.agent

import com.davils.konfetti.core.Event
import com.davils.konfetti.core.TopicKey
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.text.SafeText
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
     * The anchors of the mesh could not be read from the authority, or the ones it handed out were not taken: they
     * keep none of the anchors in use, or their version is older or far above the one in use. The agent keeps the
     * anchors in use and tries again; the same failure is told at most every five minutes.
     *
     * @property failure why, [EnrollmentFailure.Unusable] when the anchors were not taken.
     * @since 1.0.0
     */
    public class AnchorsNotRead internal constructor(public val failure: EnrollmentFailure) : AgentEvent {
        override fun toString(): String = "AnchorsNotRead($failure)"
    }

    /**
     * The control plane answered the registration or a heartbeat of the instance of this service with a refusal, such
     * as 400 for a zone it does not know or 403 for a caller that may not register it. The agent keeps trying; the same
     * refusal is told at most every five minutes. An instance that was never confirmed is not ready after 400 or 403.
     *
     * @property instance the name of the instance.
     * @property status the status of the answer.
     * @property code the code of the error the control plane named, such as `invalid` or `denied`; `unexpected` or
     *   `malformed` for an answer outside the contract.
     * @since 1.0.0
     */
    public class RegistrationRefused internal constructor(
        public val instance: String,
        public val status: Int,
        public val code: String,
    ) : AgentEvent {
        override fun toString(): String = "RegistrationRefused($instance, status=$status, code=${SafeText.text(code)})"
    }

    /**
     * The instance of this service could not be taken off the control plane during the shutdown; its endpoint
     * disappears only with the time to live of the instance.
     *
     * @property instance the name of the instance.
     * @since 1.0.0
     */
    public class DeregistrationFailed internal constructor(public val instance: String) : AgentEvent {
        override fun toString(): String = "DeregistrationFailed($instance)"
    }

    /**
     * The control plane has not confirmed the instance of this service for three heartbeats, or never did since the
     * start; the agent keeps trying, and the service keeps serving with what it knows.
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
     * The agent could not read a list of the control plane, such as because its answer is larger than a client takes;
     * it keeps what it knows, is not ready before it read every list once, and tries again. The same failure is told
     * once until the list is read.
     *
     * @property resource what the list holds, such as `endpointslices`.
     * @property reason the kind of the answer or of the failure of the call, never its content.
     * @since 1.0.0
     */
    public class ListFailed internal constructor(public val resource: String, public val reason: String) : AgentEvent {
        override fun toString(): String = "ListFailed($resource, $reason)"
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
