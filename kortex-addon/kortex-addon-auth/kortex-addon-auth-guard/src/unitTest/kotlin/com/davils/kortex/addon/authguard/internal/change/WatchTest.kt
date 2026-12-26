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

import com.davils.kortex.addon.authguard.api.model.AgentsChangeList
import com.davils.kortex.addon.authguard.fixture.Still
import com.davils.kortex.addon.authguard.fixture.Tokens
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

private fun watchOf(
    pages: suspend (String?) -> List<AgentsChangeList>?,
    time: TestTimeSource,
    freshness: Freshness = Freshness(),
    renewed: suspend (Set<String>) -> Unit,
): Watch = Watch(
    pages = pages,
    clock = Still,
    timeSource = time,
    outage = 5.minutes,
    freshness = freshness,
    renewed = renewed,
)

class WatchTest : FunSpec({
    context("the watch") {
        test("asks for everything first and then from where it stopped") {
            val asked = mutableListOf<String?>()
            val time = TestTimeSource()
            val pages: suspend (String?) -> List<AgentsChangeList>? = { position ->
                asked += position
                listOf(Tokens.page(position = "7", isWhole = position == null))
            }
            val watch = watchOf(pages, time) { }
            watch.address shouldBe null
            repeat(2) { watch.renew() shouldBe true }
            time += 5.minutes + 1.seconds
            watch.address shouldBe null
            watch.renew() shouldBe true
            watch.address shouldBe "https://example.org/auth"
            asked.shouldContainExactly(null, "7", null)
        }

        test("keeps what it knows as long as the auth service is away") {
            val answers = ArrayDeque(
                listOf(listOf(Tokens.page(Tokens.change(kind = "session", subject = "s-1"), isWhole = true)), null),
            )
            val time = TestTimeSource()
            val pages: suspend (String?) -> List<AgentsChangeList>? = { answers.removeFirst() }
            val watch = watchOf(pages, time) { }
            watch.renew() shouldBe true
            watch.renew() shouldBe false
            watch.isEnded(Tokens.token()) shouldBe true
            watch.address shouldBe "https://example.org/auth"
        }

        test("takes the position of the first page, and says whose keys changed") {
            val asked = mutableListOf<String?>()
            val renewed = mutableListOf<Set<String>>()
            val pages: suspend (String?) -> List<AgentsChangeList>? = { position ->
                asked += position
                listOf(
                    Tokens.page(Tokens.change(kind = "keys", subject = "tokens"), position = "3", next = "p"),
                    Tokens.page(Tokens.change(kind = "session", subject = "s-1"), position = "9"),
                )
            }
            val time = TestTimeSource()
            val watch = watchOf(pages, time) { tenants ->
                renewed += tenants
            }
            repeat(2) { watch.renew() shouldBe true }
            asked.shouldContainExactly(null, "3")
            renewed.first() shouldBe setOf("acme")
            watch.isEnded(Tokens.token()) shouldBe true
        }

        test("says how old what it knows is, and whose rights changed") {
            val answers = ArrayDeque(
                listOf(
                    Tokens.page(isWhole = true),
                    Tokens.page(
                        Tokens.change(kind = "policy", subject = "4"),
                        Tokens.change(kind = "rights", subject = "user:ada"),
                    ),
                ),
            )
            val time = TestTimeSource()
            val freshness = Freshness()
            val pages: suspend (String?) -> List<AgentsChangeList>? = { listOf(answers.removeFirst()) }
            val watch = watchOf(pages, time, freshness) { }
            watch.isWithin(1.minutes) shouldBe false
            watch.renew() shouldBe true
            val since = freshness.now()
            time += 30.seconds
            watch.isWithin(29.seconds) shouldBe false
            watch.isWithin(30.seconds) shouldBe true
            watch.renew() shouldBe true
            val keys = listOf("acme policy", "acme user:ada", "acme user:bob")
            keys.map { key -> freshness.isFresh(since, setOf(key)) } shouldBe listOf(false, false, true)
        }
    }
})
