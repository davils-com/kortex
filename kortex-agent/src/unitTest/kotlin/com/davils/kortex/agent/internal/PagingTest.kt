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

package com.davils.kortex.agent.internal

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf

private val numbers: List<Int> = listOf(1, 2, 3)

private fun pagingOf(pages: List<Int>, maxItems: Int): Paging<Int, Int> = Paging(
    nameOf = { item -> item.toString() },
    pageOf = { item ->
        val next = (item + 1).takeIf { found -> found in pages }
        Page(items = listOf(item), version = item.toLong(), next = next?.toString())
    },
    failureOf = { _ -> null },
    maxItems = maxItems,
) { _, token -> token?.toInt() ?: pages.first() }

class PagingTest : FunSpec({
    context("a list in pages") {
        test("is read whole up to its limit and refused one past it") {
            val whole = pagingOf(pages = numbers, maxItems = numbers.size).read()
            val listing = whole.shouldBeInstanceOf<Listing<Int>>()
            listing.items.values.toList() shouldBe numbers
            whole.version shouldBe 1L
            val refused = pagingOf(pages = numbers, maxItems = 1).read()
            refused.shouldBeInstanceOf<Unread>().reason shouldBe "TooMany"
        }

        test("names the kind of an answer that holds neither a page nor a failure, if it has a name") {
            val answers = listOf(Unit, object : Any() {})
            val reasons = answers.map { answer ->
                val paging = Paging<Any, Int>(
                    nameOf = Int::toString,
                    pageOf = { _ -> null },
                    failureOf = { _ -> null },
                    maxItems = 1,
                ) { _, _ -> answer }
                paging.read().shouldBeInstanceOf<Unread>().reason
            }
            reasons shouldBe listOf("Unit", "Unknown")
        }
    }
})
