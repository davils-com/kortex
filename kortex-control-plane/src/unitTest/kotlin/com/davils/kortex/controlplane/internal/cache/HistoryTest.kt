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

package com.davils.kortex.controlplane.internal.cache

import com.davils.kortex.controlplane.internal.registry.Change
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private const val HALF: Int = 50
private const val THIRD: Long = 3L
private const val FOURTH: Long = 4L

private fun changeOf(revision: Long, bytes: Int): Change<String> =
    Change.Put(revision = revision, resource = "resource", bytes = bytes)

private fun revisionsOf(history: History<String>): List<Long> = history.changes.map { change -> change.revision }

class HistoryTest : FunSpec({
    context("the history of a cache") {
        test("holds as many bytes as its limit and drops the oldest changes one byte past it") {
            val limits = CacheLimits(maxHistoryBytes = 2L * HALF)
            val full = History<String>(oldest = 1L).adding(listOf(changeOf(2L, HALF), changeOf(THIRD, HALF)), limits)
            revisionsOf(full) shouldBe listOf(2L, THIRD)
            listOf(full.oldest, full.bytes) shouldBe listOf(1L, 2L * HALF)
            val trimmed = full.adding(listOf(changeOf(FOURTH, 1)), limits)
            revisionsOf(trimmed) shouldBe listOf(THIRD, FOURTH)
            listOf(trimmed.oldest, trimmed.bytes) shouldBe listOf(2L, HALF + 1L)
        }

        test("keeps no change that is larger than the limit on its own, so that a watcher before it lists again") {
            val limits = CacheLimits(maxHistoryBytes = HALF.toLong())
            val history = History<String>(oldest = 1L).adding(listOf(changeOf(2L, HALF + 1)), limits)
            revisionsOf(history) shouldBe emptyList()
            listOf(history.oldest, history.bytes) shouldBe listOf(2L, 0L)
        }

        test("holds as many changes as its limit and drops the oldest one past it") {
            val limits = CacheLimits(maxHistory = 1)
            val history = History<String>(oldest = 1L).adding(
                listOf(changeOf(2L, 0), Change.Deleted(THIRD, "a")),
                limits,
            )
            revisionsOf(history) shouldBe listOf(THIRD)
            history.oldest shouldBe 2L
        }
    }
})
