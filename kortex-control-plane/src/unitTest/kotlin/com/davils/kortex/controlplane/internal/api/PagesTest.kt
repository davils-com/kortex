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
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.Codepoint
import io.kotest.property.arbitrary.az
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.map
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll
import kotlin.io.encoding.Base64
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

private const val REVISION: Long = 7L
private const val PAGE: Int = 2
private const val SMALL: Int = 10
private const val LARGE: Int = 100
private const val NAME_LENGTH: Int = 12
private const val MOST_NAMES: Int = 60
private const val TOKEN_LENGTH: Int = 600
private const val MOST_LIMIT: Int = 10

private val names: List<String> = listOf("e", "c", "a", "d", "b")

private fun pagesOf(time: TestTimeSource = TestTimeSource(), maxHeld: Int = Pages.MAX_HELD): Pages<String> =
    Pages(nameOf = { name -> name }, timeSource = time, maxHeld = maxHeld)

private suspend fun Pages<String>.after(token: String?): Listed<String>? = token?.let { found ->
    next(
        found,
        PAGE,
    ).getOrNull()
}

private suspend fun namesOf(pages: Pages<String>, listed: Listed<String>, limit: Int): List<String> {
    var page = pages.first(listed, limit = limit)
    val seen = page.items.toMutableList()
    var token = page.next
    while (token != null) {
        page = checkNotNull(pages.next(token, limit).getOrNull())
        seen += page.items
        token = page.next
    }
    return seen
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

        test("hold fewer than the limit when their items are large, and at least one") {
            val pages = Pages<String>(
                nameOf = { name -> name },
                sizeOf = { name -> LARGE.takeIf { name == "c" } ?: SMALL },
                timeSource = TestTimeSource(),
                maxBytes = SMALL * 2,
            )
            val first = pages.first(Listed(names, REVISION), limit = names.size)
            first.items shouldBe listOf("a", "b")
            val second = checkNotNull(pages.next(checkNotNull(first.next), names.size).getOrNull())
            second.items shouldBe listOf("c")
            val last = checkNotNull(pages.next(checkNotNull(second.next), names.size).getOrNull())
            last.items shouldBe listOf("d", "e")
            last.next shouldBe null
        }

        test("hold a list that was asked for twice at one revision only once") {
            val pages = pagesOf(maxHeld = 2)
            val older = pages.first(Listed(names, REVISION), limit = PAGE)
            repeat(2) { pages.first(Listed(names, REVISION + 1), limit = PAGE).items shouldBe listOf("a", "b") }
            pages.after(older.next)?.items shouldBe listOf("c", "d")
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

    context("any token and any list") {
        test("never fail on a token a caller made up and page through every name exactly once") {
            val drawn = Arb.list(Arb.string(1..NAME_LENGTH, Codepoint.az()), 0..MOST_NAMES)
            val names = drawn.map { found -> found.distinct() }
            checkAll(Arb.string(0..TOKEN_LENGTH), names, Arb.int(1..MOST_LIMIT)) { forged, listed, limit ->
                val pages = pagesOf()
                pages.next(forged, limit) shouldBe Outcome.Failure(ControlPlaneFailure.Expired)
                namesOf(pages, Listed(listed, REVISION), limit) shouldBe listed.sorted()
                val after = Base64.UrlSafe.encode("$REVISION:$forged".encodeToByteArray())
                val resumed = pages.next(after, limit).getOrNull()
                val rest = resumed?.items.orEmpty()
                rest.all { name -> name > forged && name in listed }.shouldBeTrue()
            }
        }
    }
})
