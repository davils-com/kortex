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

package com.davils.kortex.network.server.internal.failure

import com.davils.kollect.core.Family
import com.davils.kollect.core.MeterRegistry
import com.davils.kollect.core.meter.Counter
import com.davils.konfetti.core.EventBus
import com.davils.konfetti.core.publish.Emitter
import com.davils.kortex.network.server.Exposure
import com.davils.kortex.network.server.ServerEvent

private const val FAILED: String = "kortex.server.calls.failed"
private const val LISTENER: String = "listener"

internal class FailureSignals(private val exposure: Exposure, events: EventBus?, meters: MeterRegistry) {
    private val emitter: Emitter<ServerEvent> = Emitter(events, ServerEvent.TOPIC)
    private val failures: Family<Counter>

    init {
        val declared = meters.counter(FAILED) {
            description = "The calls a route outside of the operations of kapi ended with an exception."
            labelKeys(LISTENER)
        }
        failures = declared.family
    }

    fun failed(failure: Throwable) {
        failures.with(exposure.name.lowercase()).increment()
        emitter.emit { ServerEvent.CallFailed(exposure = exposure, failureType = typeOf(failure)) }
    }

    fun troubled(failure: Throwable?) {
        emitter.emit { ServerEvent.EngineTroubled(exposure = exposure, failureType = failure?.let(::typeOf)) }
    }

    private fun typeOf(failure: Throwable): String = failure::class.simpleName.orEmpty()
}
