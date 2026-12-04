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

package com.davils.kortex.controlplane.internal.api

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.controlplane.ControlPlaneFailure
import com.davils.kortex.controlplane.internal.registry.Listed
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlin.io.encoding.Base64
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

private const val REVISION: Long = 7L
private const val PAGE: Int = 2
private const val ORDERS: String = "orders"

private val names: List<String> = listOf("e", "c", "a", "d", "b")

private fun pagesOf(time: TestTimeSource = TestTimeSource(), maxHeld: Int = Pages.MAX_HELD): Pages<String> =
    Pages(nameOf = { name -> name }, timeSource = time, maxHeld = maxHeld)

private suspend fun Pages<String>.after(token: String?): Listed<String>? = token?.let { found ->
    next(
        found,
        PAGE,
    ).getOrNull()
}

class PagesTest : FunSpec({
    context("the pages of a list") {
        test("are the whole list by name without a limit or when it fits, and pages at one revision otherwise") {
            val pages = pagesOf()
            pages.first(Listed(names, REVISION), limit = null).items shouldBe names.sorted()
            pages.first(Listed(names, REVISION), limit = names.size).next shouldBe null
            val first = pages.first(Listed(names, REVISION), limit = PAGE)
            first.items shouldBe listOf("a", "b")
            val second = checkNotNull(pages.after(first.next))
            second.items shouldBe listOf("c", "d")
            second.revision shouldBe REVISION
            val last = checkNotNull(pages.after(second.next))
            last.items shouldBe listOf("e")
            last.next shouldBe null
            pages.next(checkNotNull(first.next), limit = null).getOrNull()?.items shouldBe listOf("c", "d", "e")
            val beyond = Base64.UrlSafe.encode("$REVISION:e".encodeToByteArray())
            val empty = checkNotNull(pages.next(beyond, PAGE).getOrNull())
            empty.items shouldBe emptyList()
            empty.next shouldBe null
        }

        test("expire after their retention, past the most held lists and for a token that names none") {
            val time = TestTimeSource()
            val pages = pagesOf(time = time, maxHeld = 1)
            val first = pages.first(Listed(names, REVISION), limit = PAGE)
            val token = checkNotNull(first.next)
            pages.first(Listed(names, REVISION + 1), limit = PAGE)
            pages.next(token, PAGE) shouldBe Outcome.Failure(ControlPlaneFailure.Expired)
            val fresh = checkNotNull(pages.first(Listed(names, REVISION), limit = PAGE).next)
            time += Pages.RETENTION + 1.seconds
            pages.next(fresh, PAGE) shouldBe Outcome.Failure(ControlPlaneFailure.Expired)
            pages.next("not base64!", PAGE) shouldBe Outcome.Failure(ControlPlaneFailure.Expired)
            val nameless = Base64.UrlSafe.encode("seven:a".encodeToByteArray())
            pages.next(nameless, PAGE) shouldBe Outcome.Failure(ControlPlaneFailure.Expired)
        }
    }

    context("the watches of a caller") {
        test("are admitted up to the limit and again once one ends") {
            val watchers = Watchers(maxPerCaller = PAGE)
            watchers.enter(ORDERS) shouldBe true
            watchers.enter(ORDERS) shouldBe true
            watchers.enter(ORDERS) shouldBe false
            watchers.enter("payments") shouldBe true
            watchers.heldBy(ORDERS) shouldBe PAGE
            watchers.leave(ORDERS)
            watchers.enter(ORDERS) shouldBe true
            watchers.leave(ORDERS)
            watchers.leave(ORDERS)
            watchers.heldBy(ORDERS) shouldBe 0
            watchers.leave("unknown")
            Watchers(maxPerCaller = 0).enter(ORDERS) shouldBe false
        }
    }
})
