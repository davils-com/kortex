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

package com.davils.kortex.network.server.internal.admission

import com.davils.kollect.core.Family
import com.davils.kollect.core.MeterRegistry
import com.davils.kollect.core.meter.Counter
import com.davils.konfetti.core.EventBus
import com.davils.konfetti.core.publish.Emitter
import com.davils.kore.core.concurrency.Criticality
import com.davils.kortex.core.Rejection
import com.davils.kortex.network.server.Exposure
import com.davils.kortex.network.server.ServerEvent
import kotlin.time.TimeSource

private const val REJECTED: String = "kortex.server.admission.rejected"
private const val REFUSED: String = "kortex.server.admission.refused"
private const val LISTENER: String = "listener"
private const val CRITICALITY: String = "criticality"
private const val REASON: String = "reason"

internal class AdmissionSignals(
    private val exposure: Exposure,
    events: EventBus?,
    meters: MeterRegistry,
    timeSource: TimeSource.WithComparableMarks,
) {
    private val emitter: Emitter<ServerEvent> = Emitter(events, ServerEvent.TOPIC)
    private val rejections: Family<Counter>
    private val refusals: Family<Counter>
    private val listener: String = exposure.name.lowercase()

    val shedding: Shedding = Shedding(timeSource)

    init {
        val declared = meters.counter(REJECTED) {
            description = "The calls the admission of a listener refused, or would have refused while it observes."
            labelKeys(LISTENER, CRITICALITY, REASON)
        }
        rejections = declared.family
        val answered = meters.counter(REFUSED) {
            description = "The calls the admission of a listener answered with a rejection, while it enforces."
            labelKeys(LISTENER, REASON)
        }
        refusals = answered.family
    }

    fun refused(rejection: Rejection) {
        refusals.with(listener, rejection.token).increment()
    }

    fun rejected(criticality: Criticality, rejection: Rejection) {
        rejections.with(listener, criticality.token, rejection.token).increment()
        if (rejection != Rejection.Overload) return
        val isStarted = shedding.rejected(criticality)
        if (isStarted) emitter.emit { ServerEvent.SheddingStarted(exposure) }
    }

    fun admitted() {
        val isStopped = shedding.admitted()
        if (isStopped) emitter.emit { ServerEvent.SheddingStopped(exposure) }
    }
}
