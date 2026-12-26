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

package com.davils.kortex.addon.authservice.internal.store

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

private const val OLD: String = "old"
private const val YOUNG: String = "young"
private const val NEXT: String = "next"
private const val LAST: String = "last"
private const val THIRD: Int = 3
private const val FOURTH: Int = 4
private val lifetime: Duration = 1.minutes

class RecentTest : FunSpec({
    context("what is remembered for a while") {
        test("is given back until its time is over or it is forgotten") {
            val clock = StepClock()
            val recent = Recent<String, Int>(clock = clock, lifetime = lifetime)
            recent["a"] shouldBe null
            recent.remember("a", 1)
            recent.remember("b", 2)
            recent["a"] shouldBe 1
            recent.forget("a")
            recent["a"] shouldBe null
            clock.advance(lifetime)
            recent["b"] shouldBe null
        }

        test("makes room by what is over first, and by everything when nothing is") {
            val clock = StepClock()
            val recent = Recent<String, Int>(clock = clock, lifetime = lifetime, most = 2)
            recent.remember(OLD, 1)
            clock.advance(lifetime / 2)
            recent.remember(YOUNG, 2)
            clock.advance(lifetime / 2)
            recent.remember(NEXT, THIRD)
            listOf(OLD, YOUNG, NEXT).map { key -> recent[key] } shouldBe listOf(null, 2, THIRD)
            recent.remember(LAST, FOURTH)
            listOf(YOUNG, NEXT, LAST).map { key -> recent[key] } shouldBe listOf(null, null, FOURTH)
        }
    }
})
