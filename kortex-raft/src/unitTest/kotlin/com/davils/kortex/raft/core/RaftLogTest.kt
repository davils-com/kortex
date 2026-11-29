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

@file:OptIn(DavilsInternal::class)

package com.davils.kortex.raft.core

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.raft.Entry
import com.davils.kortex.raft.HardState
import com.davils.kortex.raft.LogIndex
import com.davils.kortex.raft.Membership
import com.davils.kortex.raft.NodeId
import com.davils.kortex.raft.Payload
import com.davils.kortex.raft.Snapshot
import com.davils.kortex.raft.Term
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.io.bytestring.ByteString

private const val SNAPSHOT: Long = 2L
private const val FIRST: Long = 3L
private const val LAST: Long = 4L
private const val BEYOND: Long = 9L

private val one: Term = Term(1L)

private fun entryAt(index: Long, term: Term = one): Entry = Entry(
    index = LogIndex(index),
    term = term,
    payload = Payload.Empty,
)

private fun restoredLog(): RaftLog {
    val snapshot = Snapshot(
        index = LogIndex(2L),
        term = one,
        membership = Membership(setOf(NodeId(1L))),
        data = ByteString(),
    )
    val state = HardState(term = one, vote = null, commit = LogIndex(3L))
    return RaftLog(
        Restored(hardState = state, snapshot = snapshot, entries = (1L..4L).map { index -> entryAt(index) }),
        isKept = true,
    )
}

class RaftLogTest : FunSpec({
    context("a log restored from a snapshot") {
        test("keeps only the entries after it and the commit it kept") {
            val log = restoredLog()
            log.firstIndex shouldBe FIRST
            log.lastIndex shouldBe LAST
            log.committed shouldBe FIRST
            log.applied shouldBe 2L
            log.termOf(2L) shouldBe 1L
            log.termOf(1L) shouldBe null
            log.toApply().map { entry -> entry.index.value } shouldBe listOf(FIRST)
            log.unstable() shouldBe emptyList()
        }

        test("takes no entry it does not hold, commits only entries of a term and compacts only what it holds") {
            val log = restoredLog()
            log.maybeAppend(
                prevIndex = 4L,
                prevTerm = 2L,
                commit = 4L,
                incoming = emptyList(),
            ) shouldBe AppendResult.Mismatch
            log.maybeCommit(index = 4L, term = 2L) shouldBe false
            log.maybeCommit(index = 4L, term = 1L) shouldBe true
            log.appliedTo(1L)
            log.applied shouldBe 2L
            log.stableTo(entryAt(LAST, term = Term(SNAPSHOT)))
            log.compact(BEYOND)
            log.offset shouldBe 2L
            log.compact(FIRST)
            log.offset shouldBe FIRST
            log.lastTerm shouldBe 1L
            log.entriesFrom(start = 4L, maxCount = 1, maxBytes = 1L).size shouldBe 1
        }
    }
})
