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

package com.davils.kortex.core.tuning

import com.davils.konfetti.core.Event
import com.davils.konfetti.core.TopicKey

/**
 * What happens to the patches of tunable sections, published by every section an addon tunes on [TOPIC] of the event
 * bus of the service; the addon `Logging` writes them to the log.
 *
 * @since 1.0.0
 */
public sealed interface TuningEvent : Event {
    /**
     * A section refused a patch and keeps the value it had. The event names the places the section refused and never
     * a value, which may be a secret.
     *
     * @property section the id of the section, such as `clients`.
     * @property source the source of the patch.
     * @property revision the revision of the patch at its source.
     * @property problems the places the section refused, each with its code, such as `"/ejection" [konfig.type]`; empty
     *   when the patch could not be read at all.
     * @since 1.0.0
     */
    public class PatchRefused internal constructor(
        public val section: String,
        public val source: String,
        public val revision: Long,
        public val problems: List<String>,
    ) : TuningEvent {
        override fun toString(): String = "PatchRefused($section, $source@$revision, problems=$problems)"
    }

    /**
     * The topic of the events.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The topic the sections publish on.
         *
         * @since 1.0.0
         */
        public val TOPIC: TopicKey<TuningEvent> = TopicKey("kortex.tuning")
    }
}
