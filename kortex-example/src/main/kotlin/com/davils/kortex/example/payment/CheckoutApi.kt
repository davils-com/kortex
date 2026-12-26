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
import com.davils.kortex.addon.authguard.AuthGuardSession
import com.davils.kortex.example.payment.api.model.PaymentError
import com.davils.kortex.example.payment.api.model.PaymentOrder
import com.davils.kortex.example.payment.checkout.api.model.CheckoutError
import com.davils.kortex.example.payment.checkout.api.model.CheckoutPurchase
import com.davils.kortex.example.payment.checkout.api.model.CheckoutReceipt
import com.davils.kortex.example.payment.checkout.api.operation.CheckoutPayResponse
import com.davils.kortex.example.payment.checkout.api.server.CheckoutCheckoutService

internal const val PAY: String = "payment.pay"
internal const val AMOUNT: String = "amount"
private val refused: CheckoutError =
    CheckoutError(code = "refused", message = "No role of the user allows a payment of this amount")

internal class CheckoutApi(
    private val guard: suspend () -> AuthGuardSession,
    private val bookings: suspend () -> Bookings,
) : CheckoutCheckoutService {
    override suspend fun pay(key: String, body: CheckoutPurchase): CheckoutPayResponse {
        val session = guard()
        val decision = session.permissions.check(PAY) { attribute(AMOUNT, body.amount) }
        val caller = session.caller()?.takeIf { decision.isAllowed } ?: return CheckoutPayResponse.Forbidden(refused)
        val order = PaymentOrder(
            amount = body.amount,
            currency = body.currency,
            debtor = accountOf(caller.subject),
            creditor = body.creditor,
        )
        return when (val booked = bookings().book(key, order)) {
            is Outcome.Success -> booked.value.run { CheckoutPayResponse.Ok(CheckoutReceipt(key, entry, bookedAt)) }
            is Outcome.Failure -> refusalOf(booked.failure)
        }
    }

    private fun refusalOf(failure: BookingFailure): CheckoutPayResponse = when (failure) {
        BookingFailure.Conflict, BookingFailure.Unresolved -> {
            CheckoutPayResponse.Conflict(errorOf(failure.error))
        }

        BookingFailure.Rejected -> {
            CheckoutPayResponse.UnprocessableContent(errorOf(failure.error))
        }

        BookingFailure.Unavailable, BookingFailure.Undecided -> {
            CheckoutPayResponse.ServiceUnavailable(errorOf(failure.error))
        }
    }

    private fun errorOf(error: PaymentError): CheckoutError = CheckoutError(code = error.code, message = error.message)

    companion object {
        fun accountOf(subject: String): String {
            val digits = subject.filter(Char::isLetterOrDigit)
            return digits.uppercase()
        }
    }
}
