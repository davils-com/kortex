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

package com.davils.kortex.plugin.kron.fixture

import com.davils.kortex.core.coordination.Coordination
import com.davils.kortex.core.coordination.Coordinations
import com.davils.kortex.core.health.HealthIndicators
import com.davils.kortex.core.health.IndicatorContribution
import com.davils.kortex.core.plugin.Plugin
import com.davils.kortex.core.plugin.Unconfigured
import com.davils.kortex.core.plugin.UnconfiguredBuilder
import com.davils.kortex.core.plugin.createPlugin
import com.davils.kortex.plugin.kron.SchedulingEvent
import java.util.concurrent.ConcurrentLinkedQueue

internal val Indicators = createPlugin<List<IndicatorContribution>>(name = "indicators") {
    val contributed = collect(HealthIndicators)
    start { contributed.all() }
}

internal fun coordinating(
    coordination: Coordination,
    name: String = "fake-coordination",
): Plugin<UnconfiguredBuilder, Unconfigured, Coordination> = createPlugin(name = name) {
    contribute(Coordinations, coordination)
    start { coordination }
}

internal fun recording(
    events: ConcurrentLinkedQueue<SchedulingEvent>,
): Plugin<UnconfiguredBuilder, Unconfigured, Unit> = createPlugin(name = "recorder") {
    start {
        if (SchedulingEvent.TOPIC !in this.events) this.events.declare(SchedulingEvent.TOPIC)
        val topic = this.events[SchedulingEvent.TOPIC]
        topic.consume(name = "recorder", owner = scope) { handle { envelope -> events += envelope.payload } }
        events.clear()
    }
}
