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

package com.davils.kortex.addon.authservice.internal.passkey

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.io.bytestring.hexToByteString

private const val FAR: Int = 10

private val whole: List<String> = listOf(
    "05",
    "1818",
    "190100",
    "1a00010000",
    "1bffffffffffffffff",
    "390100",
    "4401020304",
    "6161",
    "820102",
    "a10102",
    "a1018202a10304",
    "c101",
    "f5",
    "fb3ff199999999999a",
    "80",
)

private fun endOf(hex: String, start: Int = 0): Int? = CborSpan(hex.hexToByteString()).end(start)

class CborSpanTest : FunSpec({
    context("the end of an encoded value") {
        test("is found behind everything it holds") {
            whole.forEach { hex -> endOf(hex) shouldBe hex.length / 2 }
            whole.forEach { hex -> endOf("${hex}00") shouldBe hex.length / 2 }
            endOf(hex = "0005", start = 1) shouldBe 2
        }

        test("is unknown when the value is cut off, endless or longer than its bytes") {
            listOf("", "18", "1901", "4401", "8201", "a101", "c1", "9f01ff", "1c", "5affffffff", "9b7fffffffffffffff")
                .forEach { hex -> endOf(hex) shouldBe null }
            endOf(hex = "05", start = FAR) shouldBe null
        }
    }
})
