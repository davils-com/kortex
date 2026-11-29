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

package com.davils.kortex.core.deadline

import com.davils.kortex.core.Limits
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

class CallDeadlineTest : FunSpec({
    context("reading the header") {
        test("starts a deadline of the milliseconds the caller sent") {
            val time = TestTimeSource()
            val deadline = checkNotNull(CallDeadline.parse("1500", time))
            deadline.remaining shouldBe 1500.milliseconds
            deadline.header shouldBe "1500"
            time += 1.seconds
            deadline.remaining shouldBe 500.milliseconds
            deadline.isExpired shouldBe false
            time += 1.seconds
            deadline.isExpired shouldBe true
            deadline.header shouldBe "0"
        }

        test("accepts ten digits and cuts them to the longest deadline") {
            val time = TestTimeSource()
            checkNotNull(CallDeadline.parse("9999999999", time)).remaining shouldBe Limits.MAX_DEADLINE
        }

        test("refuses eleven digits, signs, white space and nothing") {
            listOf("99999999999", "-1", "+1", " 1", "1.5", "", "1e3").forEach { header ->
                CallDeadline.parse(header) shouldBe null
            }
        }

        test("never fails on any text") {
            checkAll(Arb.string(maxSize = 20)) { header ->
                val parsed = CallDeadline.parse(header)
                val isNumber = Regex("[0-9]{1,10}").matches(header)
                (parsed != null) shouldBe isNumber
            }
        }
    }

    context("a deadline from a budget") {
        test("treats a negative budget as expired and cuts a long one") {
            val time = TestTimeSource()
            CallDeadline.after((-1).seconds, time).isExpired shouldBe true
            CallDeadline.after(Limits.MAX_DEADLINE * 2, time).remaining shouldBe Limits.MAX_DEADLINE
        }
    }

    context("the current deadline") {
        test("is the deadline in the context of the coroutine") {
            currentDeadline() shouldBe null
            val deadline = CallDeadline.after(1.seconds, TestTimeSource())
            withContext(deadline) { currentDeadline() shouldBe deadline }
            deadline.toString() shouldBe "CallDeadline(remaining=1s)"
        }
    }
})
