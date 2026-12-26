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

@file:OptIn(ExperimentalCoroutinesApi::class)

package com.davils.kortex.example.payment

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.core.coordination.Coordination
import com.davils.kortex.core.coordination.Leadership
import com.davils.kortex.example.payment.api.model.PaymentOrder
import com.davils.kortex.example.payment.fixture.CountingLedger
import com.davils.kortex.example.payment.fixture.MemoryCoordination
import com.davils.kortex.example.payment.fixture.MemoryReceipts
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val KEY: String = "order-0001"

private val order: PaymentOrder =
    PaymentOrder(amount = 5_000L, currency = "EUR", debtor = "DE-DEBTOR", creditor = "DE-CREDITOR")
private val other: PaymentOrder = order.copy(amount = 6_000L)

private fun TestScope.bookingsOf(
    coordination: Coordination?,
    ledger: Ledger = CountingLedger(),
    risk: Risk = Risk.Accepted,
    receipts: Receipts = MemoryReceipts(),
): Bookings = Bookings(
    instance = "payment-1",
    ledger = ledger,
    receipts = receipts,
    risks = { risk },
    scope = backgroundScope,
    coordination = { coordination },
)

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

        test("is found in the receipts even when the coordination is away") {
            runTest {
                val receipts = MemoryReceipts()
                val outcome = bookingsOf(MemoryCoordination()).book(KEY, order)
                val booked = checkNotNull(outcome.getOrNull())
                val bookings = bookingsOf(coordination = null, receipts = receipts)
                bookings.find(KEY) shouldBe Outcome.Failure(BookingFailure.Undecided)
                receipts.keep(booked)
                bookings.find(KEY) shouldBe Outcome.Success(booked)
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
                bookingsOf(coordination = null).refusalOf(order) shouldBe BookingFailure.Undecided
                val ledger = CountingLedger()
                val silent = MemoryCoordination()
                silent.isLoading = false
                bookingsOf(coordination = silent, ledger = ledger).refusalOf(order) shouldBe BookingFailure.Undecided
                val unsure = MemoryCoordination()
                unsure.unsaved = setOf(Journal.INTENT)
                bookingsOf(coordination = unsure, ledger = ledger).refusalOf(order) shouldBe BookingFailure.Undecided
                ledger.bookings shouldBe 0
            }
        }

        test("waited in vain for another instance to let go of the key") {
            runTest {
                val shared = MemoryCoordination()
                val holding = launch {
                    shared.campaign(lease = Journal.leaseOf(KEY), holder = "payment-2", ttl = 10.seconds).collect { }
                }
                testScheduler.runCurrent()
                bookingsOf(shared).refusalOf(order) shouldBe BookingFailure.Undecided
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
                shared.unsaved = setOf(Journal.RECORD)
                val bookings = bookingsOf(shared)
                val booked = bookings.book(KEY, order).getOrNull()
                shared.unsaved = emptySet()
                bookings.book(KEY, order).getOrNull() shouldBe booked
                shared.records.size shouldBe 2
            }
        }

        test("conflicts with another payment under its key even when its record is missing") {
            runTest {
                val shared = MemoryCoordination()
                shared.unsaved = setOf(Journal.RECORD)
                val bookings = bookingsOf(shared)
                val booked = bookings.book(KEY, order).getOrNull()
                shared.unsaved = emptySet()
                bookings.refusalOf(other) shouldBe BookingFailure.Conflict
                bookings.find(KEY) shouldBe Outcome.Success(booked)
                bookings.book(KEY, order).getOrNull() shouldBe booked
            }
        }

        test("is not known to be booked anywhere else and never booked again, however late it is repeated") {
            runTest {
                val shared = MemoryCoordination()
                shared.unsaved = setOf(Journal.RECORD)
                val booked = bookingsOf(shared).book(KEY, order)
                booked.getOrNull() shouldNotBe null
                shared.unsaved = emptySet()
                val ledger = CountingLedger()
                val elsewhere = bookingsOf(coordination = shared, ledger = ledger)
                elsewhere.find(KEY).failureOrNull() shouldBe BookingFailure.Undecided
                elsewhere.refusalOf(order) shouldBe BookingFailure.Unresolved
                elsewhere.refusalOf(other) shouldBe BookingFailure.Conflict
                ledger.bookings shouldBe 0
            }
        }

        test("is unresolved when its record cannot be read") {
            runTest {
                val shared = MemoryCoordination()
                shared.records[shared.placeOf(lease = Journal.leaseOf(KEY), key = Journal.RECORD)] = "{"
                val found = bookingsOf(shared).find(KEY)
                found.failureOrNull() shouldBe BookingFailure.Unresolved
            }
        }
    }

    context("a ledger that takes its time") {
        test("books to the end when the caller stops waiting, and the payment is found afterwards") {
            runTest {
                val ledger = CountingLedger()
                ledger.latency = 1.5.seconds
                val bookings = bookingsOf(coordination = MemoryCoordination(), ledger = ledger)
                withTimeoutOrNull(1.seconds) { bookings.book(KEY, order) } shouldBe null
                bookings.find(KEY).failureOrNull() shouldBe BookingFailure.Undecided
                bookings.finish()
                val found = bookings.find(KEY).getOrNull()
                found?.order shouldBe order
                ledger.bookings shouldBe 1
            }
        }

        test("answers simultaneous calls to one instance with the same booking") {
            runTest {
                val ledger = CountingLedger()
                ledger.latency = 300.milliseconds
                val bookings = bookingsOf(coordination = MemoryCoordination(), ledger = ledger)
                val calls = List(2) { async { bookings.book(KEY, order).getOrNull() } }
                val booked = calls.awaitAll()
                booked.toSet() shouldBe setOf(bookings.find(KEY).getOrNull())
                booked.first() shouldNotBe null
                ledger.bookings shouldBe 1
            }
        }

        test("leaves the payment unresolved and lets go of its lease when it does not answer at all") {
            runTest {
                val shared = MemoryCoordination()
                val ledger = CountingLedger()
                ledger.latency = Duration.INFINITE
                bookingsOf(coordination = shared, ledger = ledger).refusalOf(order) shouldBe BookingFailure.Unresolved
                testScheduler.currentTime shouldBe Bookings.LEDGER_LIMIT.inWholeMilliseconds
                bookingsOf(shared).refusalOf(order) shouldBe BookingFailure.Unresolved
                testScheduler.currentTime shouldBe Bookings.LEDGER_LIMIT.inWholeMilliseconds
            }
        }
    }

    context("the lease of a payment") {
        test("is let go after the booking") {
            runTest {
                val shared = MemoryCoordination()
                bookingsOf(shared).book(KEY, order)
                val campaign = shared.campaign(lease = Journal.leaseOf(KEY), holder = "payment-2", ttl = 10.seconds)
                campaign.first { state -> state is Leadership.Leading } shouldNotBe null
            }
        }
    }
})
