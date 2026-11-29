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
import com.davils.kortex.fixture.raft.SplitMix
import com.davils.kortex.raft.Entry
import com.davils.kortex.raft.HardState
import com.davils.kortex.raft.Limits
import com.davils.kortex.raft.LogIndex
import com.davils.kortex.raft.Membership
import com.davils.kortex.raft.MembershipChange
import com.davils.kortex.raft.Message
import com.davils.kortex.raft.NodeId
import com.davils.kortex.raft.Payload
import com.davils.kortex.raft.Snapshot
import com.davils.kortex.raft.Term
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlinx.io.bytestring.ByteString

private val self: NodeId = NodeId(1L)
private val peer: NodeId = NodeId(2L)
private val stranger: NodeId = NodeId(7L)
private val one: Term = Term(1L)
private val two: Term = Term(2L)
private val first: LogIndex = LogIndex(1L)
private const val GAP: Long = 3L
private const val LAST: Long = 5L

private val three: Term = Term(3L)
private val tooLong: ByteString = ByteString(ByteArray(Limits.MAX_CONTEXT_BYTES + 1))

private fun coreOf(initial: Membership): RaftCore =
    RaftCore(id = self, settings = CoreSettings(), entropy = SplitMix(1L), restored = Restored.EMPTY, initial = initial)

private fun grouped(): RaftCore = coreOf(Membership(setOf(self, peer)))

private fun append(entries: List<Entry>, term: Term = two, from: NodeId = peer): Message.Append = Message.Append(
    from = from,
    to = self,
    term = term,
    prevIndex = first,
    prevTerm = one,
    entries = entries,
    commit = first,
)

private fun entryAt(index: Long, term: Term = two, payload: Payload = Payload.Empty): Entry =
    Entry(index = LogIndex(index), term = term, payload = payload)

class AdmissionTest : FunSpec({
    context("a message") {
        test("is dropped unless it is addressed to the member and comes from one of its members") {
            grouped().step(Message.TimeoutNow(from = peer, to = stranger, term = one)) shouldBe false
            grouped().step(Message.TimeoutNow(from = self, to = self, term = one)) shouldBe false
            grouped().step(Message.TimeoutNow(from = stranger, to = self, term = one)) shouldBe false
            coreOf(Membership.EMPTY).step(append(emptyList(), from = stranger)) shouldBe true
            coreOf(Membership.EMPTY).step(Message.TimeoutNow(from = stranger, to = self, term = one)) shouldBe false
            val heartbeat = Message.Heartbeat(
                from = stranger,
                to = self,
                term = one,
                commit = LogIndex.ZERO,
                context = null,
            )
            coreOf(Membership.EMPTY).step(heartbeat) shouldBe true
            val snapshot = Snapshot(
                index = first,
                term = one,
                membership = Membership(setOf(stranger)),
                data = ByteString(),
            )
            coreOf(
                Membership.EMPTY,
            ).step(Message.InstallSnapshot(from = stranger, to = self, term = one, snapshot = snapshot)) shouldBe
                true
            val follower = grouped()
            follower.step(Message.ReadIndex(from = peer, to = self, term = one, context = ByteString())) shouldBe true
            follower.ready().messages shouldBe emptyList()
        }

        test("is dropped when it breaks the shape of its kind") {
            val core = grouped()
            core.step(
                Message.PreVote(from = peer, to = self, term = one, lastIndex = first, lastTerm = two),
            ) shouldBe false
            core.step(
                Message.Vote(from = peer, to = self, term = one, lastIndex = first, lastTerm = two, isTransfer = false),
            ) shouldBe false
            core.step(append(listOf(entryAt(GAP)))) shouldBe false
            core.step(append(listOf(entryAt(2L, term = Term.ZERO)))) shouldBe false
            core.step(append(listOf(entryAt(2L, term = three)))) shouldBe false
            val large = Payload.Command(ByteString(ByteArray(Limits.MAX_ENTRY_BYTES + 1)))
            core.step(append(listOf(entryAt(2L, payload = large)))) shouldBe false
            val many = (2L..Limits.MAX_APPEND_ENTRIES + 2L).map { index -> entryAt(index) }
            core.step(append(many)) shouldBe false
            val full = Payload.Command(ByteString(ByteArray(Limits.MAX_ENTRY_BYTES)))
            core.step(append((2L..LAST).map { index -> entryAt(index, payload = full) })) shouldBe false
            val change = Payload.Change(
                MembershipChange.Remove(peer),
            )
            core.step(append(listOf(entryAt(2L, payload = change)))) shouldBe true
            core.step(
                Message.Heartbeat(from = peer, to = self, term = one, commit = first, context = tooLong),
            ) shouldBe false
            core.step(Message.HeartbeatResponse(from = peer, to = self, term = one, context = tooLong)) shouldBe false
            core.step(Message.ReadIndex(from = peer, to = self, term = one, context = tooLong)) shouldBe false
            core.step(
                Message.ReadIndexResponse(from = peer, to = self, term = one, context = tooLong, index = first),
            ) shouldBe false
        }

        test("carrying a snapshot is dropped when the snapshot is too large, of a later term or has no voters") {
            val core = grouped()
            val members = Membership(setOf(self, peer))
            val later = Snapshot(index = first, term = three, membership = members, data = ByteString())
            core.step(Message.InstallSnapshot(from = peer, to = self, term = two, snapshot = later)) shouldBe false
            val empty = Snapshot(index = first, term = one, membership = Membership.EMPTY, data = ByteString())
            core.step(Message.InstallSnapshot(from = peer, to = self, term = two, snapshot = empty)) shouldBe false
            val fitting = Snapshot(index = LogIndex(5L), term = one, membership = members, data = ByteString())
            core.step(Message.InstallSnapshot(from = peer, to = self, term = two, snapshot = fitting)) shouldBe true
            core.ready().snapshot shouldBe fitting
        }
    }

    context("the settings and what a member kept") {
        test("keep their ranges") {
            shouldThrow<IllegalArgumentException> { CoreSettings(electionTicks = 1, heartbeatTicks = 1) }
            shouldThrow<IllegalArgumentException> { CoreSettings(maxInflight = 0) }
            shouldThrow<IllegalArgumentException> { CoreSettings(maxAppendEntries = 0) }
            shouldThrow<IllegalArgumentException> { CoreSettings(maxAppendBytes = 0L) }
            CoreSettings().toString() shouldContain "election=10"
            Restored.EMPTY.isEmpty shouldBe true
            Restored(HardState(one, null, LogIndex.ZERO), null, emptyList()).isEmpty shouldBe false
            Restored.EMPTY.toString() shouldContain "0 entries"
            ReadState(ByteString(), first).toString() shouldBe "ReadState(1)"
            Forward(context = ByteString(), index = first, term = one, isRejected = false).toString() shouldBe
                "Forward(1, rejected=false)"
            val members = Membership(setOf(self))
            val snapshot = Snapshot(index = first, term = one, membership = members, data = ByteString())
            val carrying = Ready(
                hardState = null,
                entries = emptyList(),
                snapshot = snapshot,
                committed = emptyList(),
                messages = emptyList(),
                reads = emptyList(),
                forwards = emptyList(),
            )
            carrying.isEmpty shouldBe false
        }
    }
})
