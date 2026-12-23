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
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.core.coordination.Coordination
import com.davils.kortex.core.coordination.Leadership
import com.davils.kortex.example.payment.api.model.PaymentOrder
import com.davils.kortex.example.payment.fixture.CountingLedger
import com.davils.kortex.example.payment.fixture.MemoryCoordination
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.time.Duration.Companion.seconds

private const val KEY: String = "order-0001"

private val order: PaymentOrder =
    PaymentOrder(amount = 5_000L, currency = "EUR", debtor = "DE-DEBTOR", creditor = "DE-CREDITOR")
private val other: PaymentOrder = order.copy(amount = 6_000L)

private fun bookingsOf(
    coordination: Coordination?,
    ledger: Ledger = CountingLedger(),
    risk: Risk = Risk.Accepted,
): Bookings = Bookings(holder = "payment-1", ledger = ledger, risks = { risk }, coordination = { coordination })

private suspend fun Bookings.refusalOf(payment: PaymentOrder): BookingFailure? {
    val outcome = book(KEY, payment)
    return outcome.failureOrNull()
}

class BookingsTest : FunSpec({
    context("a payment") {
        test("is booked once by all instances that get the same key at once") {
            runTest {
                val shared = MemoryCoordination()
                val ledgers = List(size = 3) { CountingLedger() }
                val calls = ledgers.map { ledger ->
                    async { bookingsOf(coordination = shared, ledger = ledger).book(KEY, order) }
                }
                val outcomes = calls.awaitAll()
                val booked = outcomes.map { outcome -> outcome.getOrNull() }
                booked.toSet() shouldHaveSize 1
                booked.first() shouldNotBe null
                ledgers.sumOf(CountingLedger::bookings) shouldBe 1
            }
        }

        test("is found by its key after it was booked, and by no other key") {
            runTest {
                val bookings = bookingsOf(MemoryCoordination())
                val booked = bookings.book(KEY, order).getOrNull()
                bookings.find(KEY) shouldBe Outcome.Success(booked)
                bookings.find("order-0002") shouldBe Outcome.Success(null)
            }
        }

        test("conflicts with another payment under the same key") {
            runTest {
                val bookings = bookingsOf(MemoryCoordination())
                bookings.book(KEY, order)
                bookings.refusalOf(other) shouldBe BookingFailure.Conflict
            }
        }
    }

    context("a payment that is not booked") {
        test("was rejected, or could not be assessed, before its key was claimed") {
            runTest {
                val shared = MemoryCoordination()
                val ledger = CountingLedger()
                val rejecting = bookingsOf(coordination = shared, ledger = ledger, risk = Risk.Rejected)
                rejecting.refusalOf(order) shouldBe BookingFailure.Rejected
                val unsure = bookingsOf(coordination = shared, ledger = ledger, risk = Risk.Unknown)
                unsure.refusalOf(order) shouldBe BookingFailure.Unavailable
                ledger.bookings shouldBe 0
                val booked = bookingsOf(coordination = shared, ledger = ledger).book(KEY, order)
                booked.getOrNull() shouldNotBe null
            }
        }

        test("met no coordination, or one that cannot answer") {
            runTest {
                bookingsOf(coordination = null).refusalOf(order) shouldBe BookingFailure.Unavailable
                val ledger = CountingLedger()
                val silent = MemoryCoordination()
                silent.isLoading = false
                bookingsOf(coordination = silent, ledger = ledger).refusalOf(order) shouldBe BookingFailure.Unavailable
                val unsure = MemoryCoordination()
                unsure.isClaiming = false
                bookingsOf(coordination = unsure, ledger = ledger).refusalOf(order) shouldBe BookingFailure.Unavailable
                ledger.bookings shouldBe 0
            }
        }

        test("waited in vain for another instance to let go of the key") {
            runTest {
                val shared = MemoryCoordination()
                val holding = launch {
                    shared.campaign(lease = Attempt.leaseOf(KEY), holder = "payment-2", ttl = 10.seconds).collect { }
                }
                testScheduler.runCurrent()
                bookingsOf(shared).refusalOf(order) shouldBe BookingFailure.Unavailable
                holding.cancel()
            }
        }
    }

    context("an attempt that ended without an answer") {
        test("is never repeated, because the ledger may have booked it") {
            runTest {
                val shared = MemoryCoordination()
                val ledger = CountingLedger()
                ledger.isBroken = true
                val bookings = bookingsOf(coordination = shared, ledger = ledger)
                bookings.refusalOf(order) shouldBe BookingFailure.Unresolved
                ledger.isBroken = false
                bookings.refusalOf(order) shouldBe BookingFailure.Unresolved
                ledger.bookings shouldBe 1
            }
        }

        test("is completed from the ledger when only its record is missing") {
            runTest {
                val shared = MemoryCoordination()
                shared.isSaving = false
                val bookings = bookingsOf(shared)
                val booked = bookings.book(KEY, order).getOrNull()
                shared.isSaving = true
                bookings.book(KEY, order).getOrNull() shouldBe booked
                shared.records.size shouldBe 1
            }
        }

        test("is unresolved when its record cannot be read") {
            runTest {
                val shared = MemoryCoordination()
                shared.records[shared.placeOf(lease = Attempt.leaseOf(KEY), key = Attempt.RECORD)] = "{"
                val found = bookingsOf(shared).find(KEY)
                found.failureOrNull() shouldBe BookingFailure.Unresolved
            }
        }
    }

    context("the lease of a payment") {
        test("is let go after the booking") {
            runTest {
                val shared = MemoryCoordination()
                bookingsOf(shared).book(KEY, order)
                val campaign = shared.campaign(lease = Attempt.leaseOf(KEY), holder = "payment-2", ttl = 10.seconds)
                campaign.first { state -> state is Leadership.Leading } shouldNotBe null
            }
        }
    }
})
