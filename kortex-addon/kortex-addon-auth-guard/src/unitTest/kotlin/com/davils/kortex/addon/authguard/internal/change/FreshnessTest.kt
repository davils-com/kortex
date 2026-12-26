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

package com.davils.kortex.addon.authguard.internal.change

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private const val USER: String = "acme user:ada"
private const val GROUP: String = "acme group:g-1"
private const val MANY: Int = 100_001

class FreshnessTest : FunSpec({
    context("what an agent holds") {
        test("is outdated by a later change of anything it depends on") {
            val freshness = Freshness()
            val since = freshness.now()
            freshness.isFresh(since, setOf(USER, GROUP)) shouldBe true
            freshness.change(listOf(GROUP))
            freshness.isFresh(since, setOf(USER, GROUP)) shouldBe false
            freshness.isFresh(since, setOf(USER)) shouldBe true
            freshness.isFresh(freshness.now(), setOf(USER, GROUP)) shouldBe true
        }

        test("is outdated as a whole when the agent lost track") {
            val freshness = Freshness()
            val since = freshness.now()
            freshness.forget()
            freshness.isFresh(since, setOf(USER)) shouldBe false
            val next = freshness.now()
            freshness.change(List(MANY) { number -> "acme user:$number" })
            freshness.isFresh(next, setOf("acme user:0")) shouldBe false
        }
    }
})
