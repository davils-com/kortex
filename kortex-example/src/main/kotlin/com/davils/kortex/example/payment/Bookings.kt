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

import com.davils.kore.core.failure.attempted
import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.core.coordination.Claim
import com.davils.kortex.core.coordination.Coordination
import com.davils.kortex.core.coordination.Leadership
import com.davils.kortex.example.payment.api.model.PaymentBooking
import com.davils.kortex.example.payment.api.model.PaymentOrder
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.produceIn
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private val tenure: Duration = 10.seconds
private val patience: Duration = 5.seconds

internal class Bookings(
    private val holder: String,
    private val ledger: Ledger,
    private val risks: Risks,
    private val coordination: () -> Coordination?,
) {
    suspend fun find(key: String): Outcome<PaymentBooking?, BookingFailure> {
        val shared = coordination() ?: return Outcome.Failure(BookingFailure.Unavailable)
        return when (val loaded = shared.load(lease = Attempt.leaseOf(key), key = Attempt.RECORD)) {
            is Outcome.Failure -> Outcome.Failure(BookingFailure.Unavailable)
            is Outcome.Success -> read(loaded.value)
        }
    }

    suspend fun book(key: String, order: PaymentOrder): Outcome<PaymentBooking, BookingFailure> =
        unlessBooked(key, order) {
            when (risks.of(order)) {
                Risk.Accepted -> once(key, order)
                Risk.Rejected -> Outcome.Failure(BookingFailure.Rejected)
                Risk.Unknown -> Outcome.Failure(BookingFailure.Unavailable)
            }
        }

    private suspend fun unlessBooked(
        key: String,
        order: PaymentOrder,
        otherwise: suspend () -> Outcome<PaymentBooking, BookingFailure>,
    ): Outcome<PaymentBooking, BookingFailure> = when (val found = find(key)) {
        is Outcome.Failure -> found
        is Outcome.Success -> found.value?.let { booking -> matched(booking, order) } ?: otherwise()
    }

    private fun matched(booking: PaymentBooking, order: PaymentOrder): Outcome<PaymentBooking, BookingFailure> {
        if (booking.order != order) return Outcome.Failure(BookingFailure.Conflict)
        return Outcome.Success(booking)
    }

    private suspend fun once(key: String, order: PaymentOrder): Outcome<PaymentBooking, BookingFailure> {
        val shared = coordination() ?: return Outcome.Failure(BookingFailure.Unavailable)
        val campaign = shared.campaign(lease = Attempt.leaseOf(key), holder = holder, ttl = tenure)
        val booked = coroutineScope {
            val tenures = campaign.filterIsInstance<Leadership.Leading>().produceIn(this)
            val leading = withTimeoutOrNull(patience) { tenures.receive() }
            val outcome = leading?.let { held ->
                val attempt = Attempt(coordination = shared, fence = held.fence, key = key, order = order)
                withContext(NonCancellable) { unlessBooked(key, order) { claimed(attempt) } }
            }
            tenures.cancel()
            outcome
        }
        return booked ?: Outcome.Failure(BookingFailure.Unavailable)
    }

    private suspend fun claimed(attempt: Attempt): Outcome<PaymentBooking, BookingFailure> =
        when (val claim = attempt.claim()) {
            is Outcome.Failure -> Outcome.Failure(BookingFailure.Unavailable)
            is Outcome.Success -> booked(attempt = attempt, entry = entryOf(attempt = attempt, claim = claim.value))
        }

    private suspend fun entryOf(attempt: Attempt, claim: Claim): Entry? = when (claim) {
        Claim.CLAIMED -> attempted { ledger.book(attempt.key, attempt.order) }.getOrNull()
        Claim.TAKEN -> attempted { ledger.find(attempt.key) }.getOrNull()
    }

    private suspend fun booked(attempt: Attempt, entry: Entry?): Outcome<PaymentBooking, BookingFailure> {
        val found = entry ?: return Outcome.Failure(BookingFailure.Unresolved)
        val booking = PaymentBooking(
            key = attempt.key,
            order = attempt.order,
            entry = found.id,
            bookedAt = found.bookedAt,
        )
        attempt.record(Json.encodeToString(booking))
        return Outcome.Success(booking)
    }

    private fun read(record: String?): Outcome<PaymentBooking?, BookingFailure> = try {
        Outcome.Success(record?.let { text -> Json.decodeFromString<PaymentBooking>(text) })
    } catch (_: SerializationException) {
        Outcome.Failure(BookingFailure.Unresolved)
    }
}
