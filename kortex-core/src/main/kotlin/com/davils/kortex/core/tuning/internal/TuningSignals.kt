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

package com.davils.kortex.core.tuning.internal

import com.davils.kollect.core.Family
import com.davils.kollect.core.MeterRegistry
import com.davils.kollect.core.meter.Counter
import com.davils.konfetti.core.EventBus
import com.davils.konfetti.core.publish.Emitter
import com.davils.kortex.core.tuning.TuningEvent

private const val REFUSALS: String = "kortex.tuning.refusals"
private const val SECTION: String = "section"

internal class TuningSignals(events: EventBus, meters: MeterRegistry) {
    private val emitter: Emitter<TuningEvent> = Emitter(events, TuningEvent.TOPIC)
    private val refusals: Family<Counter>

    init {
        val declared = meters.counter(REFUSALS) {
            description = "The patches a tunable section refused, by section."
            labelKeys(SECTION)
        }
        refusals = declared.family
    }

    fun refused(event: TuningEvent.PatchRefused) {
        refusals.with(event.section).increment()
        val _ = emitter.send(event)
    }
}
