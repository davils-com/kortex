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
import com.davils.kortex.core.coordination.Claim
import com.davils.kortex.core.coordination.Coordination
import com.davils.kortex.core.coordination.CoordinationFailure
import com.davils.kortex.core.coordination.Fence
import com.davils.kortex.example.payment.api.model.PaymentOrder
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days

private const val CLAIM: String = "booked"
private val retention: Duration = 30.days

internal class Attempt(
    private val coordination: Coordination,
    private val fence: Fence,
    val key: String,
    val order: PaymentOrder,
) {
    suspend fun claim(): Outcome<Claim, CoordinationFailure> =
        coordination.claim(lease = leaseOf(key), fence = fence, key = CLAIM, retention = retention)

    suspend fun record(booking: String) {
        val _ = coordination.save(lease = leaseOf(key), fence = fence, key = RECORD, value = booking)
    }

    override fun toString(): String = "Attempt($fence)"

    companion object {
        const val RECORD: String = "booking"

        fun leaseOf(key: String): String = "payment-$key"
    }
}
