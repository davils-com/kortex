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

import com.davils.kortex.addon.authguard.fixture.Tokens
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val SESSION: String = "session"
private const val ACCOUNT: String = "account"
private const val USER: String = "ada"

class RevocationsTest : FunSpec({
    context("what ended") {
        test("ends a token of the same tenant only") {
            val revocations = Revocations()
            revocations.replace(listOf(Tokens.change(kind = SESSION, subject = "s-1", tenant = "other")))
            revocations.isEnded(Tokens.token()) shouldBe false
            revocations.replace(listOf(Tokens.change(kind = SESSION, subject = "s-1")))
            revocations.isEnded(Tokens.token()) shouldBe true
        }

        test("lets a user in again with a token of a later login, but never with one of an ended session") {
            val revocations = Revocations()
            val later = Tokens.start + 1.minutes
            revocations.replace(listOf(Tokens.change(kind = ACCOUNT, subject = USER)))
            revocations.isEnded(Tokens.token()) shouldBe true
            revocations.isEnded(Tokens.token(later)) shouldBe false
            revocations.add(listOf(Tokens.change(kind = SESSION, subject = "s-1")), Tokens.start)
            revocations.isEnded(Tokens.token(later)) shouldBe true
        }

        test("counts by its latest time, in whatever order it arrives") {
            val revocations = Revocations()
            val later = Tokens.start + 30.seconds
            revocations.add(listOf(Tokens.change(kind = ACCOUNT, subject = USER, at = later)), Tokens.start)
            revocations.add(listOf(Tokens.change(kind = ACCOUNT, subject = USER)), Tokens.start)
            revocations.isEnded(Tokens.token(later)) shouldBe true
        }

        test("names the app that asked first, too") {
            val revocations = Revocations()
            revocations.replace(listOf(Tokens.change(kind = "client", subject = "orders")))
            revocations.isEnded(Tokens.token()) shouldBe true
        }

        test("is forgotten when no token of its time is valid any more") {
            val revocations = Revocations()
            val keys = Tokens.change(kind = "keys", subject = "k").copy(until = null)
            revocations.replace(listOf(Tokens.change(kind = SESSION, subject = "s-1"), keys))
            revocations.size shouldBe 1
            revocations.add(emptyList(), Tokens.start + 8.minutes)
            revocations.size shouldBe 0
        }
    }
})
