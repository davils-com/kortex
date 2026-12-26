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

package com.davils.kortex.addon.authservice

import com.davils.konfetti.core.Event
import com.davils.konfetti.core.TopicKey
import com.davils.kore.core.annotation.DavilsInternal

/**
 * What the addon [Auth] did, published on [TOPIC] of the event bus of the service. No event names a user, an address of
 * one or a secret; who signed in or changed what is in the audit of the tenant.
 *
 * @since 1.0.0
 */
public sealed interface AuthEvent : Event {
    /**
     * Messages to users do not get through; the addon tries again.
     *
     * @property kind the kind of the last message that did not.
     * @since 1.0.0
     */
    public class MessagesDelayed internal constructor(public val kind: String) : AuthEvent {
        override fun toString(): String = "MessagesDelayed($kind)"
    }

    /**
     * A message was given up: its recipient was refused, it waited for a day, or no key opens it any more.
     *
     * @property kind the kind of the message.
     * @since 1.0.0
     */
    public class MessageDropped internal constructor(public val kind: String) : AuthEvent {
        override fun toString(): String = "MessageDropped($kind)"
    }

    /**
     * The service uses new keys, or new certificates for the mail server.
     *
     * @property name the file of the keys, or `mail`.
     * @since 1.0.0
     */
    public class MaterialRotated internal constructor(public val name: String) : AuthEvent {
        /**
         * Shows the name.
         *
         * @return the event as text.
         * @since 1.0.0
         */
        override fun toString(): String = "MaterialRotated($name)"
    }

    /**
     * New keys or certificates cannot be used, and the last good ones stay in use.
     *
     * @property name the file of the keys, or `mail`.
     * @property reason what is wrong with them.
     * @since 1.0.0
     */
    public class MaterialRefused internal constructor(public val name: String, public val reason: String) : AuthEvent {
        /**
         * Shows the name and the reason.
         *
         * @return the event as text.
         * @since 1.0.0
         */
        override fun toString(): String = "MaterialRefused($name, $reason)"
    }

    /**
     * A tenant has a new key for its tokens, or an old one is gone.
     *
     * @property tenant the id of the tenant.
     * @since 1.0.0
     */
    public class SigningKeysChanged internal constructor(public val tenant: String) : AuthEvent {
        /**
         * Shows the tenant.
         *
         * @return the event as text.
         * @since 1.0.0
         */
        override fun toString(): String = "SigningKeysChanged($tenant)"
    }

    /**
     * A user took an emergency role. The audit trail tells who, which one and why.
     *
     * @property tenant the id of the tenant.
     * @since 1.0.0
     */
    public class EmergencyAccess internal constructor(public val tenant: String) : AuthEvent {
        /**
         * Shows the tenant.
         *
         * @return the event as text.
         * @since 1.0.0
         */
        override fun toString(): String = "EmergencyAccess($tenant)"
    }

    /**
     * The topic of the events.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The topic the addon publishes on.
         *
         * @since 1.0.0
         */
        public val TOPIC: TopicKey<AuthEvent> = TopicKey("kortex.auth")
    }
}
