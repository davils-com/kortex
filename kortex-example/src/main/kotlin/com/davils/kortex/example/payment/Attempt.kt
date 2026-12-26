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
import com.davils.kortex.core.coordination.CoordinationFailure
import com.davils.kortex.core.coordination.Fence
import com.davils.kortex.example.payment.api.model.PaymentBooking
import com.davils.kortex.example.payment.api.model.PaymentOrder

internal class Attempt(
    private val journal: Journal,
    private val fence: Fence,
    val key: String,
    val order: PaymentOrder,
) {
    suspend fun standing(): Standing = journal.standing()

    suspend fun begin(): Outcome<Unit, CoordinationFailure> = journal.begin(fence, order)

    suspend fun record(booking: PaymentBooking): Outcome<Unit, CoordinationFailure> = journal.record(fence, booking)

    override fun toString(): String = "Attempt($fence)"
}
