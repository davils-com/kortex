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

@file:OptIn(ExperimentalCoroutinesApi::class)

package com.davils.kortex.addon.authservice.internal.password

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

private const val LATE: Int = 9

class PasswordWorkTest : FunSpec({
    context("the work on passwords") {
        test("runs so many at a time, lets some wait and turns the rest away at once") {
            runTest {
                val work = PasswordWork(parallel = 2, waiting = 1)
                val gate = CompletableDeferred<Unit>()
                val running = mutableListOf<Int>()
                val started = List(3) { index ->
                    async {
                        work.run {
                            running += index
                            gate.await()
                            index
                        }
                    }
                }
                runCurrent()
                running shouldBe listOf(0, 1)
                work.run { LATE } shouldBe null
                started.last().cancelAndJoin()
                val next = async { work.run { LATE } }
                runCurrent()
                gate.complete(Unit)
                started.take(2).map { job -> job.await() } shouldBe listOf(0, 1)
                next.await() shouldBe LATE
            }
        }

        test("frees its place when the work fails") {
            runTest {
                val work = PasswordWork(parallel = 1, waiting = 0)
                shouldThrow<IllegalStateException> { work.run<Int> { error("broken") } }
                work.run { 1 } shouldBe 1
            }
        }
    }
})
