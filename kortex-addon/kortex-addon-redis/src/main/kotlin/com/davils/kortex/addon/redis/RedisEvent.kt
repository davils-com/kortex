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

package com.davils.kortex.addon.redis

import com.davils.konfetti.core.Event
import com.davils.konfetti.core.TopicKey
import kotlin.time.Duration
import kotlin.time.Instant

/**
 * What the addon [Redis] did, published on [TOPIC], or on its own [topic] for a named one, of the event bus of the
 * service; what happens to the connections is a `ClientEvent` of kredis. No event holds a secret, a key or a value.
 *
 * @since 1.0.0
 */
public sealed interface RedisEvent : Event {
    /**
     * The name of the Redis in the telemetry, such as `redis`.
     *
     * @since 1.0.0
     */
    public val server: String

    /**
     * The service reached Redis for the first time.
     *
     * @property server the name of the Redis in the telemetry.
     * @property topology how the servers belong together.
     * @since 1.0.0
     */
    public class Reached internal constructor(override val server: String, public val topology: RedisTopology) :
        RedisEvent {
        override fun toString(): String = "Reached($server, topology=$topology)"
    }

    /**
     * New certificates are in use for new connections.
     *
     * @property server the name of the Redis in the telemetry.
     * @property expiresAt when the first certificate of the identity expires, or `null` without an identity.
     * @since 1.0.0
     */
    public class TlsRotated internal constructor(override val server: String, public val expiresAt: Instant?) :
        RedisEvent {
        override fun toString(): String = "TlsRotated($server, expiresAt=${expiresAt ?: "none"})"
    }

    /**
     * New certificates were refused, the last good ones stay in use.
     *
     * @property server the name of the Redis in the telemetry.
     * @property reason why, without the content of a file.
     * @since 1.0.0
     */
    public class TlsRefused internal constructor(override val server: String, public val reason: String) :
        RedisEvent {
        override fun toString(): String = "TlsRefused($server, reason=$reason)"
    }

    /**
     * The connections were closed while calls were still in flight, which failed.
     *
     * @property server the name of the Redis in the telemetry.
     * @property timeout how long the addon waited for them.
     * @since 1.0.0
     */
    public class Interrupted internal constructor(override val server: String, public val timeout: Duration) :
        RedisEvent {
        override fun toString(): String = "Interrupted($server, timeout=$timeout)"
    }

    /**
     * The topic of the events.
     *
     * @since 1.0.0
     */
    public companion object {
        private const val LABEL: String = "redis"

        /**
         * The topic the addon publishes on.
         *
         * @since 1.0.0
         */
        public val TOPIC: TopicKey<RedisEvent> = topicOf(LABEL)

        /**
         * The topic of the server [name] of the service, which the addon of [redis] publishes on.
         *
         * @param name the name of the server, as [redis] takes it.
         * @return the topic.
         * @throws IllegalArgumentException if [name] breaks the rule of [redis].
         * @since 1.0.0
         */
        public fun topic(name: String): TopicKey<RedisEvent> {
            require(isRedisName(name)) { "The name is a lower-case letter, then letters, digits and hyphens" }
            return topicOf("$LABEL-$name")
        }

        internal fun topicOf(label: String): TopicKey<RedisEvent> =
            TopicKey("kortex." + label.replaceFirst(oldChar = '-', newChar = '.'))
    }
}
