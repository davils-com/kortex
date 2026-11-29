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

package com.davils.kortex.core

import com.davils.konfetti.core.Event
import com.davils.konfetti.core.TopicKey

/**
 * What happens to a service in its life, published on [TOPIC] of its event bus. No event carries a secret or a
 * message of a plugin.
 *
 * @since 1.0.0
 */
public sealed interface ServiceEvent : Event {
    /**
     * The service the event is about.
     *
     * @since 1.0.0
     */
    public val service: ServiceIdentity

    /**
     * Every plugin of the service started.
     *
     * @property service the service.
     * @property plugins the names of the plugins, in the order they started.
     * @since 1.0.0
     */
    public class Started(override val service: ServiceIdentity, public val plugins: List<String>) : ServiceEvent {
        override fun equals(other: Any?): Boolean =
            other is Started && other.service == service && other.plugins == plugins

        override fun hashCode(): Int = listOf(service, plugins).hashCode()

        override fun toString(): String = "Started(service=$service, plugins=$plugins)"
    }

    /**
     * The service did not start; every plugin that had started was stopped again.
     *
     * @property service the service.
     * @property failure why.
     * @since 1.0.0
     */
    public class StartFailed(override val service: ServiceIdentity, public val failure: StartFailure) : ServiceEvent {
        override fun equals(other: Any?): Boolean =
            other is StartFailed && other.service == service && other.failure == failure

        override fun hashCode(): Int = listOf(service, failure).hashCode()

        override fun toString(): String = "StartFailed(service=$service, failure=$failure)"
    }

    /**
     * The coordinated shutdown of the service began.
     *
     * @property service the service.
     * @since 1.0.0
     */
    public class Stopping(override val service: ServiceIdentity) : ServiceEvent {
        override fun equals(other: Any?): Boolean = other is Stopping && other.service == service

        override fun hashCode(): Int = service.hashCode()

        override fun toString(): String = "Stopping(service=$service)"
    }

    /**
     * The topic of the events of services.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The key of the topic.
         *
         * @since 1.0.0
         */
        public val TOPIC: TopicKey<ServiceEvent> = TopicKey("kortex.service")
    }
}
