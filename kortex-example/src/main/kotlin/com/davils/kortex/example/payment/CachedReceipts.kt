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

package com.davils.kortex.example.payment

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.example.payment.api.model.PaymentBooking
import com.davils.kredis.cache.Cache
import com.davils.kredis.cache.Namespace
import com.davils.kredis.serialization.Serialized
import kotlin.time.Duration.Companion.hours

private val lifetime = 24.hours

internal class CachedReceipts(private val cache: Cache) : Receipts {
    private val bookings: Namespace<PaymentBooking> = Namespace.of("bookings", Serialized.json<PaymentBooking>())

    override suspend fun find(key: String): PaymentBooking? =
        bookings.keyOrNull(key)?.let { place -> cache.get(place).getOrNull() }

    override suspend fun keep(booking: PaymentBooking) {
        val place = bookings.keyOrNull(booking.key) ?: return
        val kept = cache.put(key = place, value = booking, lifetime = lifetime)
        check(kept is Outcome.Success) { "The receipt was not kept: $kept" }
    }

    override fun toString(): String = "CachedReceipts"
}
