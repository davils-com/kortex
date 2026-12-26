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

package com.davils.kortex.agent.fixture

import com.davils.kollect.core.MeterRegistry
import com.davils.kollect.core.meterRegistry
import com.davils.kollect.core.snapshot.GaugePoint
import com.davils.kollect.core.snapshot.SumPoint
import com.davils.konfetti.core.EventBus
import com.davils.konfetti.core.eventBus
import com.davils.konfetti.core.publish.Emitter
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.agent.AgentEvent
import com.davils.kortex.agent.internal.RenewalReports
import com.davils.kortex.network.enrollment.renewal.Validity
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

const val RENEWALS: String = "kortex.agent.certificate.renewals"
const val REMAINING: String = "kortex.agent.certificate.remaining"

val now: Instant = Instant.fromEpochSeconds(1_800_000_000L)

val fixed: Clock = object : Clock {
    override fun now(): Instant = now
}

internal class Probe(val events: EventBus, val meters: MeterRegistry) {
    val seen: MutableList<AgentEvent> = mutableListOf()

    fun reportOf(validity: () -> Validity): RenewalReports =
        RenewalReports(events = events, meters = meters, validity = validity, clock = fixed)

    suspend fun awaitEvents(count: Int) {
        withTimeout(20.seconds) {
            while (seen.size < count) delay(10.milliseconds)
        }
    }

    fun total(name: String): Double {
        val snapshot = meters.snapshot()
        val family = snapshot.families.first { found -> found.descriptor.name.value == name }
        return family.points.sumOf { point -> (point as? SumPoint)?.value ?: (point as GaugePoint).value }
    }
}

internal suspend fun probed(dispatcher: CoroutineDispatcher = Dispatchers.Default, block: suspend (Probe) -> Unit) {
    val scope = CoroutineScope(SupervisorJob() + dispatcher)
    try {
        val probe = Probe(events = eventBus(scope), meters = meterRegistry())
        Emitter(probe.events, AgentEvent.TOPIC)
        val topic = probe.events[AgentEvent.TOPIC]
        topic.consume(name = "probe") { handle { envelope -> probe.seen += envelope.payload } }
        block(probe)
    } finally {
        scope.cancel()
    }
}
