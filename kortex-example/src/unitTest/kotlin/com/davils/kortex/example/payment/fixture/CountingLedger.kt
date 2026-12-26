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

package com.davils.kortex.example.payment.fixture

import com.davils.kortex.example.payment.Entry
import com.davils.kortex.example.payment.Ledger
import com.davils.kortex.example.payment.api.model.PaymentOrder
import kotlinx.coroutines.delay
import kotlin.time.Duration
import kotlin.time.Instant

private const val BOOKED_AT: Long = 1_800_000_000L

internal class CountingLedger : Ledger {
    private val entries: MutableMap<String, Entry> = mutableMapOf()
    var isBroken: Boolean = false
    var latency: Duration = Duration.ZERO
    var bookings: Int = 0
        private set

    override suspend fun book(key: String, order: PaymentOrder): Entry {
        bookings += 1
        delay(latency)
        check(!isBroken) { "The ledger is closed" }
        val entry = Entry(id = "entry-$bookings", order = order, bookedAt = Instant.fromEpochSeconds(BOOKED_AT))
        entries[key] = entry
        return entry
    }

    override suspend fun find(key: String): Entry? = entries[key]
}
