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

package com.davils.kortex.core

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll

private const val TOO_LONG: Int = 17

private val tokens: Set<String> = Rejection.entries.map { reason -> reason.token }.toSet()

class RejectionTest : FunSpec({
    context("reading a reason") {
        test("reads every token exactly and nothing else") {
            Rejection.entries.forEach { reason -> Rejection.parseOrNull(reason.token) shouldBe reason }
            listOf("Deadline", " drain", "overload ", "", "d".repeat(TOO_LONG)).forEach { text ->
                Rejection.parseOrNull(text) shouldBe null
            }
        }

        test("reads a reason from no text other than its token") {
            checkAll(Arb.string(maxSize = 24)) { text ->
                (Rejection.parseOrNull(text) != null) shouldBe (text in tokens)
            }
        }
    }
})
