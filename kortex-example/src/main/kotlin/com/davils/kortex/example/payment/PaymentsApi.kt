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
import com.davils.kortex.example.payment.api.model.PaymentError
import com.davils.kortex.example.payment.api.model.PaymentOrder
import com.davils.kortex.example.payment.api.operation.PaymentBookResponse
import com.davils.kortex.example.payment.api.operation.PaymentFindResponse
import com.davils.kortex.example.payment.api.server.PaymentPaymentsService

private val unknown: PaymentError = PaymentError(code = "unknown", message = "No payment was booked under this key")

internal class PaymentsApi(private val bookings: suspend () -> Bookings) : PaymentPaymentsService {
    override suspend fun book(key: String, body: PaymentOrder): PaymentBookResponse =
        when (val booked = bookings().book(key, body)) {
            is Outcome.Success -> PaymentBookResponse.Ok(booked.value)
            is Outcome.Failure -> refusalOf(booked.failure)
        }

    override suspend fun find(key: String): PaymentFindResponse = when (val found = bookings().find(key)) {
        is Outcome.Failure -> PaymentFindResponse.ServiceUnavailable(found.failure.error)
        is Outcome.Success -> found.value?.let(PaymentFindResponse::Ok) ?: PaymentFindResponse.NotFound(unknown)
    }

    private fun refusalOf(failure: BookingFailure): PaymentBookResponse = when (failure) {
        BookingFailure.Conflict, BookingFailure.Unresolved -> PaymentBookResponse.Conflict(failure.error)
        BookingFailure.Rejected -> PaymentBookResponse.UnprocessableContent(failure.error)
        BookingFailure.Unavailable, BookingFailure.Undecided -> PaymentBookResponse.ServiceUnavailable(failure.error)
    }
}
