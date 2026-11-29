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

package com.davils.kortex.raft.internal

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.validation.validate
import com.davils.kortex.raft.Entry
import com.davils.kortex.raft.LogIndex
import com.davils.kortex.raft.Membership
import com.davils.kortex.raft.NodeId
import com.davils.kortex.raft.Payload
import com.davils.kortex.raft.RaftBuilder
import com.davils.kortex.raft.RaftConfiguration
import com.davils.kortex.raft.RaftFailure
import com.davils.kortex.raft.Term
import com.davils.kortex.raft.core.CoreSettings
import com.davils.kortex.raft.core.Refusal
import com.davils.kortex.raft.memoryStorage
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith

private const val WRITTEN: Long = 3L
private const val MISSING_AND_OUT_OF_RANGE: Int = 4

private fun entryAt(index: Long): Entry = Entry(index = LogIndex(index), term = Term(1L), payload = Payload.Empty)

class InternalsTest : FunSpec({
    context("a refusal of the core") {
        test("becomes the failure of the node") {
            val leader = NodeId(2L)
            Refusal.entries.map { refusal -> failureOf(refusal, leader) } shouldBe listOf(
                RaftFailure.NotLeader(leader),
                RaftFailure.TransferInProgress,
                RaftFailure.ChangePending,
                RaftFailure.InvalidChange,
                RaftFailure.TooLarge,
                RaftFailure.InvalidChange,
            )
        }
    }

    context("the storage in memory") {
        test("replaces entries from the first written on and drops what a snapshot replaced") {
            val storage = memoryStorage()
            storage.log.write(emptyList())
            storage.log.write((1L..WRITTEN).map(::entryAt))
            storage.log.write(listOf(entryAt(2L)))
            storage.log.read().map { entry -> entry.index.value } shouldBe listOf(1L, 2L)
            storage.log.compact(LogIndex(1L))
            storage.log.read().map { entry -> entry.index.value } shouldBe listOf(2L)
            storage.snapshots.read() shouldBe null
        }
    }

    context("the settings of the core and a configuration") {
        test("refuse what is out of range and a part that is missing") {
            shouldThrow<IllegalArgumentException> { CoreSettings(electionTicks = 2, heartbeatTicks = 2) }
            shouldThrow<IllegalArgumentException> { CoreSettings(heartbeatTicks = 0) }
            RaftFailure.NotLeader(null).hashCode() shouldBe RaftFailure.NotLeader(null).hashCode()
            shouldThrow<IllegalArgumentException> { CoreSettings(maxInflight = Int.MAX_VALUE) }
            shouldThrow<IllegalArgumentException> { CoreSettings(maxAppendEntries = Int.MAX_VALUE) }
            shouldThrow<IllegalArgumentException> { CoreSettings(maxAppendBytes = Long.MAX_VALUE) }
            val incomplete = RaftConfiguration(
                node = null,
                members = Membership.EMPTY,
                storage = memoryStorage(),
                sender = null,
                stateMachine = null,
                tick = RaftBuilder.DEFAULT_TICK,
                electionTicks = RaftBuilder.DEFAULT_ELECTION_TICKS,
                heartbeatTicks = RaftBuilder.DEFAULT_ELECTION_TICKS,
                snapshotEvery = RaftBuilder.DEFAULT_SNAPSHOT_EVERY,
                inboxCapacity = RaftBuilder.DEFAULT_INBOX,
            )
            shouldThrow<IllegalStateException> { incomplete.id }
            shouldThrow<IllegalStateException> { incomplete.transport }
            shouldThrow<IllegalStateException> { incomplete.machine }
            incomplete.validate("raft").errors.size shouldBe MISSING_AND_OUT_OF_RANGE
            incomplete.toString() shouldStartWith "RaftConfiguration(0, "
        }
    }
})
