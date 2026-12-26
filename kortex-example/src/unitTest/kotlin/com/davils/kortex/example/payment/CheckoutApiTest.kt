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
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class CheckoutApiTest : FunSpec({
    context("the account of a person") {
        test("is their own and one the ledger takes") {
            val account = CheckoutApi.accountOf("019b5d3e-7c1a-7b52-9f3e-2a4d6c8e0f11")
            account shouldBe "019B5D3E7C1A7B529F3E2A4D6C8E0F11"
            val order = PaymentOrder(amount = 1, currency = "EUR", debtor = account, creditor = account)
            order.debtor shouldBe account
        }
    }
})
