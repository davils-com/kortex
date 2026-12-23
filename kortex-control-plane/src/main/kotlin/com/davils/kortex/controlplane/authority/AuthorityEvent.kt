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

/**
 * What the authority of a mesh hands out, published by [Authority] on [TOPIC] of the event bus of the service, so that
 * it can be audited. An event names identities and the public part of a token, never a token, a digest or a key.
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
