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

package com.davils.kortex.controlplane.etcd

import com.davils.konfetti.core.Event
import com.davils.konfetti.core.TopicKey

/**
 * What the addon [Etcd] reports about its etcd, published on [TOPIC] of the event bus of the service.
 * @since 1.0.0
 */
public sealed interface EtcdEvent : Event {
    /**
     * etcd has an alarm, such as `NOSPACE` once its quota is used up: it answers reads and refuses writes until an
     * operator freed space and cleared the alarm. Reported once a minute for as long as it lasts.
     * @property reasons what the member reported.
     * @since 1.0.0
     */
    public class AlarmRaised internal constructor(public val reasons: List<String>) : EtcdEvent {
        override fun toString(): String = "AlarmRaised(${reasons.joinToString()})"
    }

    /**
     * The topic of the events.
     * @since 1.0.0
     */
    public companion object {
        /**
         * The topic the addon publishes on.
         * @since 1.0.0
         */
        public val TOPIC: TopicKey<EtcdEvent> = TopicKey("kortex.etcd")
    }
}
