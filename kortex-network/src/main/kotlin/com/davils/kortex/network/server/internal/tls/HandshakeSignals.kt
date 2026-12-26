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

package com.davils.kortex.network.server.internal.tls

import com.davils.kollect.core.Family
import com.davils.kollect.core.MeterRegistry
import com.davils.kollect.core.meter.Counter
import com.davils.konfetti.core.EventBus
import com.davils.konfetti.core.publish.Emitter
import com.davils.kortex.network.server.Exposure
import com.davils.kortex.network.server.ServerEvent
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.time.ComparableTimeMark
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

private const val REFUSED: String = "kortex.server.handshakes.refused"
private const val LISTENER: String = "listener"
private const val REASON: String = "reason"

@OptIn(ExperimentalAtomicApi::class)
internal class HandshakeSignals(
    private val exposure: Exposure,
    events: EventBus?,
    meters: MeterRegistry,
    private val timeSource: TimeSource.WithComparableMarks,
) {
    private val emitter: Emitter<ServerEvent> = Emitter(events, ServerEvent.TOPIC)
    private val refusals: Family<Counter>
    private val listener: String = exposure.name.lowercase()
    private val last: AtomicReference<ComparableTimeMark?> = AtomicReference(null)

    init {
        val declared = meters.counter(REFUSED) {
            description = "The connections a listener closed before or during their TLS handshake."
            labelKeys(LISTENER, REASON)
        }
        refusals = declared.family
    }

    fun refused(refusal: HandshakeRefusal) {
        refusals.with(listener, refusal.token).increment()
        val previous = last.exchange(timeSource.markNow())
        val isStarted = previous == null || previous.elapsedNow() >= QUIET
        if (isStarted) emitter.emit { ServerEvent.HandshakesRefused(exposure) }
    }

    companion object {
        val QUIET: Duration = 10.seconds
    }
}
