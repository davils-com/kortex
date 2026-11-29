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

@file:OptIn(ExperimentalSerializationApi::class)

package com.davils.kortex.raft.internal.wire

import com.davils.kortex.raft.Entry
import com.davils.kortex.raft.LogIndex
import com.davils.kortex.raft.Membership
import com.davils.kortex.raft.MembershipChange
import com.davils.kortex.raft.Message
import com.davils.kortex.raft.NodeId
import com.davils.kortex.raft.Payload
import com.davils.kortex.raft.Snapshot
import com.davils.kortex.raft.Term
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.byte
import io.kotest.property.arbitrary.byteArray
import io.kotest.property.arbitrary.int
import io.kotest.property.checkAll
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.encodeToByteString
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.cbor.Cbor

private const val MAX_GARBAGE: Int = 256
private const val CHUNK: Int = 3
private const val STATE: String = "abcdefgh"
private const val OTHER: Long = 9L

private val first: NodeId = NodeId(1L)
private val second: NodeId = NodeId(2L)
private val one: Term = Term(1L)
private val index: LogIndex = LogIndex(1L)
private val context: ByteString = "read".encodeToByteString()
private val members: Membership = Membership(voters = setOf(first), learners = setOf(second))

private val entries: List<Entry> = listOf(
    Entry(index = index, term = one, payload = Payload.Empty),
    Entry(index = LogIndex(2L), term = one, payload = Payload.Command("c".encodeToByteString())),
    Entry(index = LogIndex(3L), term = one, payload = Payload.Change(MembershipChange.AddLearner(second))),
    Entry(index = LogIndex(4L), term = one, payload = Payload.Change(MembershipChange.Promote(second))),
    Entry(index = LogIndex(5L), term = one, payload = Payload.Change(MembershipChange.Remove(second))),
    Entry(index = LogIndex(6L), term = one, payload = Payload.Members(members)),
)

private val messages: List<Message> = listOf(
    Message.PreVote(from = first, to = second, term = one, lastIndex = index, lastTerm = one),
    Message.PreVoteResponse(from = first, to = second, term = one, isGranted = true),
    Message.Vote(from = first, to = second, term = one, lastIndex = index, lastTerm = one, isTransfer = true),
    Message.VoteResponse(from = first, to = second, term = one, isGranted = false),
    Message.Append(
        from = first,
        to = second,
        term = one,
        prevIndex = index,
        prevTerm = one,
        entries = entries,
        commit = index,
    ),
    Message.AppendResponse(from = first, to = second, term = one, isRejected = true, index = index, hint = index),
    Message.Heartbeat(from = first, to = second, term = one, commit = index, context = context),
    Message.Heartbeat(from = first, to = second, term = one, commit = index, context = null),
    Message.HeartbeatResponse(from = first, to = second, term = one, context = context),
    Message.TimeoutNow(from = first, to = second, term = one),
    Message.ReadIndex(from = first, to = second, term = one, context = context),
    Message.ReadIndexResponse(from = first, to = second, term = one, context = context, index = index),
    Message.Propose(from = first, to = second, term = one, context = context, command = "c".encodeToByteString()),
    Message.ProposeResponse(from = first, to = second, term = one, context = context, index = index, isRejected = true),
)

private fun snapshotOf(data: String): Message.InstallSnapshot = Message.InstallSnapshot(
    from = first,
    to = second,
    term = one,
    snapshot = Snapshot(index = index, term = one, membership = members, data = data.encodeToByteString()),
)

class RaftWireTest : FunSpec({
    context("a batch of messages") {
        test("comes back as it was sent, without the snapshots") {
            RaftWire.decode(RaftWire.encode(messages + snapshotOf("s"))) shouldBe messages
        }

        test("comes back as it was sent when every field is written, also the ones at their defaults") {
            val written = WireBatch(messages.mapNotNull(::wireOf))
            decodedOf(written, cbor = complete) shouldBe messages
            val chunk = chunksOf(snapshotOf("s"), size = CHUNK).single()
            val bytes = ByteString(complete.encodeToByteArray(WireChunk.serializer(), chunk))
            RaftWire.decodeChunk(bytes)?.data shouldBe chunk.data
            RaftWire.decodeChunk(RaftWire.encode(messages)) shouldBe null
        }

        test("that is not CBOR or names what does not exist is dropped") {
            checkAll(Arb.byteArray(Arb.int(0..MAX_GARBAGE), Arb.byte())) { bytes -> RaftWire.decode(ByteString(bytes)) }
            RaftWire.decode(ByteString()).shouldBeEmpty()
            val unknown = WireBatch(listOf(WireMessage(kind = 99, from = 1L, to = 2L, term = 1L)))
            val bogus = WireBatch(listOf(WireMessage(kind = 9, from = 1L, to = 2L, term = 1L)))
            val nobody = WireBatch(listOf(WireMessage(kind = 8, from = 0L, to = 2L, term = 1L)))
            val entry = WireEntry(index = 1L, term = 1L, kind = 99)
            val strange = WireBatch(
                listOf(WireMessage(kind = 4, from = 1L, to = 2L, term = 1L, entries = listOf(entry))),
            )
            listOf(unknown, bogus, nobody, strange).forEach { batch -> decodedOf(batch).shouldBeEmpty() }
            val proposalWithoutCommand = WireMessage(kind = 11, from = 1L, to = 2L, term = 1L, context = byteArrayOf(1))
            val contextless = WireMessage(kind = 11, from = 1L, to = 2L, term = 1L, data = byteArrayOf(1))
            val unanswered = WireMessage(kind = 12, from = 1L, to = 2L, term = 1L)
            decodedOf(WireBatch(listOf(proposalWithoutCommand, contextless, unanswered))).shouldBeEmpty()
            val readless = WireBatch(listOf(WireMessage(kind = 10, from = 1L, to = 2L, term = 1L)))
            decodedOf(readless).shouldBeEmpty()
            val commandless = WireEntry(index = 1L, term = 1L, kind = 1)
            decodedOf(
                WireBatch(listOf(WireMessage(kind = 4, from = 1L, to = 2L, term = 1L, entries = listOf(commandless)))),
            ).shouldBeEmpty()
        }
    }

    context("a snapshot") {
        test("drops what a chunk of another snapshot from the same sender started and what overflows its total") {
            val chunks = chunksOf(snapshotOf(STATE), size = CHUNK)
            val foreign = listOf(
                copyOf(chunks[1], index = OTHER),
                copyOf(chunks[1], snapshotTerm = OTHER),
                copyOf(chunks[1], total = OTHER),
            )
            foreign.forEach { chunk ->
                val assembly = Assembly()
                assembly.accept(chunks[0]) shouldBe null
                assembly.accept(chunk) shouldBe null
                assembly.accept(chunks[1]) shouldBe null
                assembly.accept(chunks[2]) shouldBe null
            }
            val overflowing = copyOf(chunks[0], total = 1L)
            Assembly().accept(overflowing) shouldBe null
        }

        test("is sent in chunks and assembled once its last chunk arrived") {
            val message = snapshotOf(STATE)
            val chunks = chunksOf(message, CHUNK)
            chunks.size shouldBe CHUNK
            val assembly = Assembly()
            val leading = chunks.dropLast(1)
            leading.forEach { chunk ->
                val sent = checkNotNull(RaftWire.decodeChunk(RaftWire.encode(chunk)))
                assembly.accept(sent) shouldBe null
            }
            assembly.accept(chunks.last()) shouldBe message
            val empty = snapshotOf("")
            assembly.accept(chunksOf(empty, CHUNK).single()) shouldBe empty
        }

        test("drops a chunk that does not continue the snapshot it assembles and starts again at offset 0") {
            val message = snapshotOf(STATE)
            val chunks = chunksOf(message, CHUNK)
            val assembly = Assembly()
            assembly.accept(chunks[1]) shouldBe null
            assembly.accept(chunks[0]) shouldBe null
            assembly.accept(chunks[2]) shouldBe null
            chunks.forEach { chunk -> assembly.accept(chunk) }
            val oversized = copyOf(chunks[0], total = Long.MAX_VALUE)
            assembly.accept(oversized) shouldBe null
            assembly.accept(chunks[0]) shouldBe null
            assembly.accept(chunksOf(snapshotOf("other"), size = CHUNK).first()) shouldBe null
            assembly.accept(chunksOf(snapshotOf("abc"), size = CHUNK).single()) shouldBe snapshotOf("abc")
            assembly.accept(nobodyOf(chunks[0])) shouldBe null
            RaftWire.decodeChunk(ByteString()) shouldBe null
        }
    }
})

private fun copyOf(
    chunk: WireChunk,
    total: Long = chunk.total,
    from: Long = chunk.from,
    index: Long = chunk.index,
    snapshotTerm: Long = chunk.snapshotTerm,
): WireChunk = WireChunk(
    from = from,
    to = chunk.to,
    term = chunk.term,
    index = index,
    snapshotTerm = snapshotTerm,
    voters = chunk.voters,
    learners = chunk.learners,
    offset = chunk.offset,
    total = total,
    data = chunk.data,
)

private fun nobodyOf(chunk: WireChunk): WireChunk {
    val whole = chunksOf(snapshotOf("x"), size = CHUNK).single()
    return copyOf(whole, total = whole.total, from = 0L).takeIf { chunk.offset == 0L } ?: whole
}

private val complete: Cbor = Cbor { encodeDefaults = true }

private fun decodedOf(batch: WireBatch, cbor: Cbor = Cbor): List<Message> {
    val bytes = cbor.encodeToByteArray(WireBatch.serializer(), batch)
    return RaftWire.decode(ByteString(bytes))
}
