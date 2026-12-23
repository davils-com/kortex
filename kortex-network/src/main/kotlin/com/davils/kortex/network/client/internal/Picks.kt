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
package com.davils.kortex.network.client.internal

import com.davils.kollect.core.Family
import com.davils.kollect.core.MeterRegistry
import com.davils.kollect.core.meter.Counter

private const val PICKS: String = "kortex.client.picks"
private const val SERVICE: String = "service"
private const val TIER: String = "tier"

internal class Picks(private val counters: List<Counter>) {
    fun zoned(tier: Int) {
        counters[tier].increment()
    }

    fun panicked() {
        counters[PANIC].increment()
    }

    fun unrouted() {
        counters[ANY].increment()
    }

    companion object {
        private const val PANIC: Int = FAR_TIER + 1
        private const val ANY: Int = PANIC + 1
        private val LABELS: List<String> = listOf("zone", "cell", "region", "far", "panic", "any")

        fun family(meters: MeterRegistry): Family<Counter> {
            val declared = meters.counter(PICKS) {
                description = "The endpoints the clients picked by the service they called and the tier they took."
                labelKeys(SERVICE, TIER)
            }
            return declared.family
        }

        fun of(family: Family<Counter>, service: String): Picks =
            Picks(LABELS.map { tier -> family.with(service, tier) })
    }
}
