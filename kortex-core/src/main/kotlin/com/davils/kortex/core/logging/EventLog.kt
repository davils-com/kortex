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

package com.davils.kortex.core.logging

import com.davils.konfetti.core.Event
import com.davils.konfetti.core.EventBus
import com.davils.konfetti.core.TopicKey
import com.davils.konfetti.core.consume.Consumption
import com.davils.kore.core.failure.isolated
import com.davils.kore.kheck.Logger
import kotlinx.coroutines.CoroutineScope

private const val CONSUMER: String = "kortex-logging"

/**
 * How [Logging] writes the events of [topic]: an addon contributes it under [EventLogs], and while [Logging] runs,
 * every event of [topic] reaches [write]. The topic is declared if nobody declared it yet.
 *
 * [write] runs inside `isolated` of Kore, so a failure of it costs only the record of one event. It must log only
 * what an event may show and never a secret.
 *
 * @param T the type of the events.
 * @property topic the topic whose events are logged.
 * @param write writes one event to the logger.
 * @since 1.0.0
 */
public class EventLog<T : Event>(public val topic: TopicKey<T>, private val write: Logger.(T) -> Unit) {
    internal fun follow(bus: EventBus, logger: Logger, owner: CoroutineScope): Consumption {
        if (topic !in bus) bus.declare(topic)
        val declared = bus[topic]
        return declared.consume(name = CONSUMER, owner = owner) {
            handle { envelope -> isolated { logger.write(envelope.payload) } }
        }
    }

    override fun toString(): String = "EventLog(${topic.name})"
}
