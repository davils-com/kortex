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

package com.davils.kortex.network.server

import com.davils.konfetti.core.Event
import com.davils.konfetti.core.TopicKey

/**
 * What the listeners of a service report on the topic [TOPIC]: only changes of state, never single calls, and never
 * a header, a body or the identity of a caller.
 *
 * @since 1.0.0
 */
public sealed interface ServerEvent : Event {
    /**
     * A listener began to refuse calls because it is overloaded, after it had refused none for ten seconds.
     *
     * @property exposure the kind of listener.
     * @since 1.0.0
     */
    public class SheddingStarted internal constructor(public val exposure: Exposure) : ServerEvent {
        override fun toString(): String = "SheddingStarted($exposure)"
    }

    /**
     * A listener has refused no call for ten seconds since it began to refuse calls.
     *
     * @property exposure the kind of listener.
     * @since 1.0.0
     */
    public class SheddingStopped internal constructor(public val exposure: Exposure) : ServerEvent {
        override fun toString(): String = "SheddingStopped($exposure)"
    }

    /**
     * The topic of the events of the listeners.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The topic `kortex.server`.
         *
         * @since 1.0.0
         */
        public val TOPIC: TopicKey<ServerEvent> = TopicKey("kortex.server")
    }
}
