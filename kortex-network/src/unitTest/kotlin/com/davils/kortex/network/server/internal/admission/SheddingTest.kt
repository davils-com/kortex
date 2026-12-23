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

package com.davils.kortex.network.server.internal.admission

import com.davils.kore.core.concurrency.Criticality
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

class SheddingTest : FunSpec({
    context("an episode of shedding") {
        test("starts with the first refusal and ends only after ten quiet seconds") {
            val time = TestTimeSource()
            val shedding = Shedding(time)
            shedding.admitted() shouldBe false
            shedding.rejected(Criticality.Sheddable) shouldBe true
            shedding.rejected(Criticality.Sheddable) shouldBe false
            shedding.isShedding shouldBe true
            time += 9.seconds
            shedding.admitted() shouldBe false
            time += 1.seconds
            shedding.admitted() shouldBe true
            shedding.isShedding shouldBe false
        }

        test("degrades only after thirty seconds of refusing critical calls") {
            val time = TestTimeSource()
            val shedding = Shedding(time)
            shedding.rejected(Criticality.Sheddable)
            time += 31.seconds
            shedding.rejected(Criticality.Sheddable)
            shedding.isDegraded shouldBe false
            shedding.rejected(Criticality.Critical)
            repeat(times = 3) {
                time += 9.seconds
                shedding.rejected(Criticality.CriticalPlus)
            }
            shedding.isDegraded shouldBe false
            time += 3.seconds
            shedding.rejected(Criticality.Critical)
            shedding.isDegraded shouldBe true
        }

        test("forgets critical refusals after ten quiet seconds") {
            val time = TestTimeSource()
            val shedding = Shedding(time)
            shedding.rejected(Criticality.Critical)
            time += 11.seconds
            shedding.rejected(Criticality.Sheddable)
            time += 25.seconds
            shedding.rejected(Criticality.Critical)
            time += 5.seconds
            shedding.rejected(Criticality.Critical)
            shedding.isDegraded shouldBe false
            time += 11.seconds
            shedding.isDegraded shouldBe false
        }
    }
})
