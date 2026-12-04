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

package com.davils.kortex.core.criticality

import com.davils.kore.core.Limits
import com.davils.kore.core.concurrency.Criticality
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll
import kotlinx.coroutines.withContext

private val tokens: Set<String> = Criticality.entries.map { level -> level.token }.toSet()

class CallCriticalityTest : FunSpec({
    context("reading the header") {
        test("reads every token exactly") {
            Criticality.entries.forEach { level -> CallCriticality.parse(level.token)?.level shouldBe level }
        }

        test("refuses other case, white space, unknown levels and nothing") {
            listOf("Critical", "CRITICAL", " critical", "critical ", "critical\n", "urgent", "").forEach { text ->
                CallCriticality.parse(text) shouldBe null
            }
        }

        test("refuses a text past the longest level") {
            val pastLimit = "critical-plus" + "x".repeat(Limits.MAX_CRITICALITY_TEXT_LENGTH)
            CallCriticality.parse(pastLimit) shouldBe null
        }

        test("reads a level from no text other than its token") {
            checkAll(Arb.string(maxSize = 24)) { text ->
                (CallCriticality.parse(text) != null) shouldBe (text in tokens)
            }
        }
    }

    context("the criticality of a call") {
        test("is carried in the context and written as its token") {
            currentCriticality() shouldBe null
            val criticality = CallCriticality(Criticality.SheddablePlus)
            withContext(criticality) { currentCriticality()?.header shouldBe "sheddable-plus" }
            criticality.toString() shouldBe "CallCriticality(sheddable-plus)"
        }
    }
})
