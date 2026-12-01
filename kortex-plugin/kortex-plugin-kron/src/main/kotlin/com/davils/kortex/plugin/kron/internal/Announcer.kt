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

package com.davils.kortex.plugin.kron.internal

import com.davils.konfetti.core.EventBus
import com.davils.konfetti.core.Topic
import com.davils.kore.core.failure.contained
import com.davils.kortex.plugin.kron.SchedulingEvent

internal class Announcer(bus: EventBus) {
    private val topic: Topic<SchedulingEvent> = topicOf(bus)

    fun announce(event: SchedulingEvent) {
        val target = topic.takeIf { listened -> listened.hasConsumers } ?: return
        contained { target.offer(event) }
    }

    private companion object {
        fun topicOf(bus: EventBus): Topic<SchedulingEvent> {
            if (SchedulingEvent.TOPIC !in bus) bus.declare(SchedulingEvent.TOPIC)
            return bus[SchedulingEvent.TOPIC]
        }
    }
}
