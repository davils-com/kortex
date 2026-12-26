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

package com.davils.kortex.addon.authguard

import com.davils.konfetti.core.Event
import com.davils.konfetti.core.TopicKey
import com.davils.kortex.addon.authguard.permission.DecisionReason

/**
 * What the addon [AuthGuard] noticed, published on [TOPIC] of the event bus of the service. No event names a user.
 *
 * @since 1.0.0
 */
public sealed interface AuthGuardEvent : Event {
    /**
     * The guard knows what ended and checks tokens, for the first time or again.
     *
     * @since 1.0.0
     */
    public data object Current : AuthGuardEvent

    /**
     * The auth service did not answer for [AuthGuardModel.outageTime], and the guard refuses every token until it does.
     *
     * @since 1.0.0
     */
    public data object Outdated : AuthGuardEvent

    /**
     * An operation or a check asked for something the agent did not declare, and the call was refused.
     *
     * @property permission what was asked for.
     * @since 1.0.0
     */
    public class Undeclared(public val permission: String) : AuthGuardEvent {
        /**
         * Shows the permission.
         *
         * @return the event as text.
         * @since 1.0.0
         */
        override fun toString(): String = "Undeclared($permission)"
    }

    /**
     * A tenant tries its policy out, and a call went on that would be refused otherwise.
     *
     * @property permission what the call asked for.
     * @property reason why it would be refused.
     * @since 1.0.0
     */
    public class Probed(public val permission: String, public val reason: DecisionReason) : AuthGuardEvent {
        /**
         * Shows the permission and the reason.
         *
         * @return the event as text.
         * @since 1.0.0
         */
        override fun toString(): String = "Probed($permission, $reason)"
    }

    /**
     * The auth service did not take the permissions of the agent, because one of them belongs to another agent.
     *
     * @since 1.0.0
     */
    public data object CatalogRefused : AuthGuardEvent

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
        public val TOPIC: TopicKey<AuthGuardEvent> = TopicKey("kortex.auth.guard")
    }
}
