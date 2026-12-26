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

package com.davils.kortex.addon.config

import com.davils.konfetti.core.Event
import com.davils.konfetti.core.TopicKey
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList

/**
 * What became of the files of the sections that `launch` loaded, published by the addon [Config] on [TOPIC] of the
 * event bus of the service. No event holds a value.
 *
 * @since 1.0.0
 */
public sealed interface ReloadEvent : Event {
    /**
     * The id of the section.
     *
     * @since 1.0.0
     */
    public val section: String

    /**
     * The files changed and the section received the change; when it refuses it, `TuningEvent.PatchRefused` says why.
     *
     * @property section the id of the section.
     * @param keys the keys of the section that differ from the values the service started with.
     * @since 1.0.0
     */
    public class Changed internal constructor(override val section: String, keys: List<String>) : ReloadEvent {
        /**
         * The keys of the section that differ from the values the service started with.
         *
         * @since 1.0.0
         */
        public val keys: List<String> = keys.immutableList()

        override fun toString(): String = "Changed($section, keys=$keys)"
    }

    /**
     * The files are not valid or cannot be read, so that the section keeps its last good values.
     *
     * @property section the id of the section.
     * @param problems the places the section refused, each with its code.
     * @since 1.0.0
     */
    public class Refused internal constructor(override val section: String, problems: List<String>) : ReloadEvent {
        /**
         * The places the section refused, each with its code.
         *
         * @since 1.0.0
         */
        public val problems: List<String> = problems.immutableList()

        override fun toString(): String = "Refused($section, problems=$problems)"
    }

    /**
     * The files hold a change that only the next start takes over.
     *
     * @property section the id of the section.
     * @since 1.0.0
     */
    public class RestartRequired internal constructor(override val section: String) : ReloadEvent {
        override fun toString(): String = "RestartRequired($section)"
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
        public val TOPIC: TopicKey<ReloadEvent> = TopicKey("kortex.config")
    }
}
