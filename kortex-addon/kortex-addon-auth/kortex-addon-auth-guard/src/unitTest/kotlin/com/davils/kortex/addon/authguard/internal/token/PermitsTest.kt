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

package com.davils.kortex.addon.authguard.internal.token

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private const val REFUND: String = "payment.refund"

private fun missing(vararg scopes: String): Set<String> =
    Permits.missing(scopes = scopes.toSet(), demanded = setOf(REFUND))

class PermitsTest : FunSpec({
    context("a scope") {
        test("covers the permission of its name, those below it, or all of them") {
            listOf(REFUND, "payment", Permits.EVERYTHING).forEach { scope -> missing(scope) shouldBe emptySet() }
            val foreign = listOf("pay", "payment.", "payment.refund.all", "orders", "")
            foreign.forEach { scope -> missing(scope) shouldBe setOf(REFUND) }
            missing() shouldBe setOf(REFUND)
        }
    }
})
