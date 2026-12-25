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

import com.davils.kortex.example.payment.api.model.PaymentError

internal enum class BookingFailure(private val code: String, private val message: String) {
    Conflict("conflict", "The key belongs to another payment"),
    Rejected("rejected", "The payment was assessed as too risky"),
    Unresolved("unresolved", "An earlier attempt ended without an answer, an operator has to look at it"),
    Unavailable("unavailable", "Nothing was booked, a later attempt may succeed"),
    Undecided("undecided", "Whether the payment was booked is not known, repeat the call under the same key"),
    ;

    val error: PaymentError get() = PaymentError(code = code, message = message)
}
