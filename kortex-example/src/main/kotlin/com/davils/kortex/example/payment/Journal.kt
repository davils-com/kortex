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
import com.davils.kortex.core.coordination.Coordination
import com.davils.kortex.core.coordination.CoordinationFailure
import com.davils.kortex.core.coordination.Fence
import com.davils.kortex.example.payment.api.model.PaymentBooking
import com.davils.kortex.example.payment.api.model.PaymentOrder
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

internal class Journal(private val coordination: Coordination, private val key: String) {
    suspend fun standing(): Standing = readOr(RECORD) { booked ->
        booked?.let { text -> Standing.Booked(Json.decodeFromString<PaymentBooking>(text)) } ?: begun()
    }

    suspend fun begin(fence: Fence, order: PaymentOrder): Outcome<Unit, CoordinationFailure> =
        write(fence = fence, name = INTENT, text = Json.encodeToString(order))

    suspend fun record(fence: Fence, booking: PaymentBooking): Outcome<Unit, CoordinationFailure> =
        write(fence = fence, name = RECORD, text = Json.encodeToString(booking))

    override fun toString(): String = "Journal"

    private suspend fun begun(): Standing = readOr(INTENT) { intended ->
        intended?.let { text -> Standing.Begun(Json.decodeFromString<PaymentOrder>(text)) } ?: Standing.Free
    }

    private suspend fun readOr(name: String, decode: suspend (String?) -> Standing): Standing =
        when (val loaded = coordination.load(lease = leaseOf(key), key = name)) {
            is Outcome.Failure -> Standing.Unread(BookingFailure.Undecided)
            is Outcome.Success -> decoded(loaded.value, decode)
        }

    private suspend fun decoded(text: String?, decode: suspend (String?) -> Standing): Standing = try {
        decode(text)
    } catch (_: SerializationException) {
        Standing.Unread(BookingFailure.Unresolved)
    }

    private suspend fun write(fence: Fence, name: String, text: String): Outcome<Unit, CoordinationFailure> =
        coordination.save(lease = leaseOf(key), fence = fence, key = name, value = text)

    companion object {
        const val INTENT: String = "intent"

        const val RECORD: String = "booking"

        fun leaseOf(key: String): String = "payment-$key"
    }
}
