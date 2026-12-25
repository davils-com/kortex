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

import com.davils.kortex.example.payment.api.model.PaymentOrder
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private const val KEY: String = "order-0001"

private val order: PaymentOrder =
    PaymentOrder(amount = 5_000L, currency = "EUR", debtor = "DE-DEBTOR", creditor = "DE-CREDITOR")

class LocalLedgerTest : FunSpec({
    context("the ledger in memory") {
        test("keeps an entry per key and refuses a second one") {
            val ledger = LocalLedger()
            ledger.find(KEY) shouldBe null
            val entry = ledger.book(KEY, order)
            entry.order shouldBe order
            ledger.find(KEY) shouldBe entry
            shouldThrow<IllegalStateException> { ledger.book(KEY, order) }
        }
    }
})
