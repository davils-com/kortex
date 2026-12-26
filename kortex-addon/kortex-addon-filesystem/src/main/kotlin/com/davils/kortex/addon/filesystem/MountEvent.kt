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

package com.davils.kortex.addon.filesystem

import com.davils.konfetti.core.Event
import com.davils.konfetti.core.TopicKey

/**
 * What the addon [FileSystem] reports about the directories of its mounts, published on [TOPIC] of the event bus of the
 * service. What happens inside the mounts is reported by katalog on the topic of its own events.
 *
 * @since 1.0.0
 */
public sealed interface MountEvent : Event {
    /**
     * The name of the mount.
     *
     * @since 1.0.0
     */
    public val mount: String

    /**
     * The system does not tell who may write to the directory of a mount, so nothing was checked.
     *
     * @since 1.0.0
     */
    public class WritersUnknown internal constructor(override val mount: String) : MountEvent {
        override fun toString(): String = "WritersUnknown($mount)"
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
        public val TOPIC: TopicKey<MountEvent> = TopicKey("kortex.filesystem")
    }
}
