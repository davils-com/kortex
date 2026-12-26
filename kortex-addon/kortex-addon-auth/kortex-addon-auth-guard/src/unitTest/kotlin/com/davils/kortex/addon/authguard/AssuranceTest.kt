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

package com.davils.kortex.addon.authguard

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class AssuranceTest : FunSpec({
    context("a level") {
        test("satisfies itself and every weaker one") {
            Assurance.entries.forEach { level ->
                val satisfied = Assurance.entries.filter { demanded -> level.satisfies(demanded) }
                satisfied shouldBe Assurance.entries.take(level.ordinal + 1)
            }
        }

        test("is found by the value of its claim, and an unknown value is no level") {
            Assurance.entries.forEach { level -> Assurance.of(level.reference) shouldBe level }
            Assurance.of("0") shouldBe null
        }
    }
})
