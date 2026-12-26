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

package com.davils.kortex.addon.authguard.internal.token

import com.davils.kollect.core.MeterRegistry
import com.davils.kollect.core.meter.Counter

internal class Decisions(meters: MeterRegistry) {
    private val counters: Map<String, Counter>

    init {
        val declared = meters.counter("kortex.auth.guard.decisions") {
            description = "The calls with a token by what the guard decided."
            labelKeys("decision")
        }
        counters = known.associateWith { decision -> declared.family.with(decision) }
    }

    fun count(decision: String) {
        counters.getValue(decision).increment()
    }

    companion object {
        const val GRANTED: String = "granted"
        const val FORBIDDEN: String = "forbidden"
        const val UNPROVEN: String = "unproven"
        const val INVALID: String = "invalid"
        const val ENDED: String = "ended"
        const val UNAVAILABLE: String = "unavailable"
        private val known: List<String> = listOf(GRANTED, FORBIDDEN, UNPROVEN, INVALID, ENDED, UNAVAILABLE)
    }
}
