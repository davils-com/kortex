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

package com.davils.kortex.network.internal

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TestTimeSource

private const val SUBJECT: String = "orders IllegalStateException"

class RepeatsTest : FunSpec({
    context("a line that repeats") {
        test("is written once per interval with the number of those left out") {
            val time = TestTimeSource()
            val repeats = Repeats()
            repeats.attach(time)
            repeats.omittedOf(SUBJECT) shouldBe 0
            repeats.omittedOf(SUBJECT) shouldBe null
            time += Repeats.INTERVAL - 1.milliseconds
            repeats.omittedOf(SUBJECT) shouldBe null
            repeats.omittedOf("another") shouldBe 0
            time += 1.milliseconds
            repeats.omittedOf(SUBJECT) shouldBe 2
        }

        test("shares one place with every further subject once there are too many") {
            val repeats = Repeats()
            repeats.attach(TestTimeSource())
            repeat(Repeats.MAX_SUBJECTS) { index -> repeats.omittedOf("subject $index") shouldBe 0 }
            repeats.omittedOf("one more") shouldBe 0
            repeats.omittedOf("yet another") shouldBe null
            repeats.omittedOf("subject 0") shouldBe null
        }
    }
})
