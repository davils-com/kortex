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
import com.davils.kore.core.identity.UuidV7
import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.core.coordination.Coordination
import com.davils.kortex.core.coordination.Leadership
import com.davils.kortex.example.payment.api.model.PaymentBooking
import com.davils.kortex.example.payment.api.model.PaymentOrder
import kotlinx.coroutines.CompletableJob
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.produceIn
import kotlinx.coroutines.job
import kotlinx.coroutines.plus
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private val tenure: Duration = 10.seconds
private val patience: Duration = 5.seconds

internal class Bookings(
    private val instance: String,
    private val ledger: Ledger,
    private val receipts: Receipts,
    private val risks: Risks,
    private val scope: CoroutineScope,
    private val coordination: () -> Coordination?,
) {
    private val open: CompletableJob = SupervisorJob(scope.coroutineContext.job)

    suspend fun find(key: String): Outcome<PaymentBooking?, BookingFailure> {
        val receipt = receipts.find(key)
        return receipt?.let { booking -> Outcome.Success(booking) } ?: recalled(key)
    }

    private suspend fun recalled(key: String): Outcome<PaymentBooking?, BookingFailure> {
        val shared = coordination() ?: return Outcome.Failure(BookingFailure.Undecided)
        return when (val standing = Journal(shared, key).standing()) {
            Standing.Free -> Outcome.Success(null)
            is Standing.Begun -> Outcome.Failure(BookingFailure.Undecided)
            is Standing.Booked -> Outcome.Success(standing.booking)
            is Standing.Unread -> Outcome.Failure(standing.failure)
        }
    }

    suspend fun book(key: String, order: PaymentOrder): Outcome<PaymentBooking, BookingFailure> {
        val shared = coordination() ?: return Outcome.Failure(BookingFailure.Undecided)
        return when (val standing = Journal(shared, key).standing()) {
            Standing.Free -> assessed(shared, key, order)
            is Standing.Begun -> once(shared, key, order)
            is Standing.Booked -> matched(standing.booking, order)
            is Standing.Unread -> Outcome.Failure(standing.failure)
        }
    }

    suspend fun finish() {
        val _ = open.complete()
        open.join()
    }

    private suspend fun assessed(
        shared: Coordination,
        key: String,
        order: PaymentOrder,
    ): Outcome<PaymentBooking, BookingFailure> = when (risks.of(order)) {
        Risk.Accepted -> once(shared, key, order)
        Risk.Rejected -> Outcome.Failure(BookingFailure.Rejected)
        Risk.Unknown -> Outcome.Failure(BookingFailure.Unavailable)
    }

    private suspend fun once(
        shared: Coordination,
        key: String,
        order: PaymentOrder,
    ): Outcome<PaymentBooking, BookingFailure> {
        val work = (scope + open).async { led(shared, key, order) }
        return work.await()
    }

    private suspend fun led(
        shared: Coordination,
        key: String,
        order: PaymentOrder,
    ): Outcome<PaymentBooking, BookingFailure> = coroutineScope {
        val holder = "$instance:${UuidV7.random()}"
        val campaign = shared.campaign(lease = Journal.leaseOf(key), holder = holder, ttl = tenure)
        val tenures = campaign.filterIsInstance<Leadership.Leading>().produceIn(this)
        val leading = withTimeoutOrNull(patience) { tenures.receive() }
        val outcome = leading?.let { held ->
            settled(Attempt(journal = Journal(shared, key), fence = held.fence, key = key, order = order))
        }
        tenures.cancel()
        outcome ?: Outcome.Failure(BookingFailure.Undecided)
    }

    private suspend fun settled(attempt: Attempt): Outcome<PaymentBooking, BookingFailure> =
        when (val standing = attempt.standing()) {
            Standing.Free -> booked(attempt)
            is Standing.Begun -> recovered(attempt, standing.order)
            is Standing.Booked -> matched(standing.booking, attempt.order)
            is Standing.Unread -> Outcome.Failure(standing.failure)
        }

    private suspend fun booked(attempt: Attempt): Outcome<PaymentBooking, BookingFailure> {
        if (attempt.begin() is Outcome.Failure) return Outcome.Failure(BookingFailure.Undecided)
        return recorded(attempt, answered { ledger.book(attempt.key, attempt.order) })
    }

    private suspend fun recovered(attempt: Attempt, begun: PaymentOrder): Outcome<PaymentBooking, BookingFailure> {
        val entry = answered { ledger.find(attempt.key) }
        val isForeign = entry == null && begun != attempt.order
        if (isForeign) return Outcome.Failure(BookingFailure.Conflict)
        return recorded(attempt, entry)
    }

    private suspend fun recorded(attempt: Attempt, entry: Entry?): Outcome<PaymentBooking, BookingFailure> {
        val found = entry ?: return Outcome.Failure(BookingFailure.Unresolved)
        val booking = PaymentBooking(
            key = attempt.key,
            order = found.order,
            entry = found.id,
            bookedAt = found.bookedAt,
        )
        val _ = attempt.record(booking)
        return matched(booking, attempt.order)
    }

    private suspend fun answered(ask: suspend () -> Entry?): Entry? =
        withTimeoutOrNull(LEDGER_LIMIT) { attempted { ask() }.getOrNull() }

    private fun matched(booking: PaymentBooking, order: PaymentOrder): Outcome<PaymentBooking, BookingFailure> {
        if (booking.order != order) return Outcome.Failure(BookingFailure.Conflict)
        return Outcome.Success(booking)
    }

    companion object {
        val LEDGER_LIMIT: Duration = 30.seconds
    }
}
