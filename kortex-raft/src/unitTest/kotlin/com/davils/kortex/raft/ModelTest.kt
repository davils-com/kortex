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

package com.davils.kortex.raft

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldNotContain
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.encodeToByteString

private const val SECRET: String = "secret"

private val first: NodeId = NodeId(1L)
private val second: NodeId = NodeId(2L)
private val one: Term = Term(1L)
private val index: LogIndex = LogIndex(1L)
private val data: ByteString = SECRET.encodeToByteString()
private val context: ByteString = "c".encodeToByteString()
private val members: Membership = Membership(setOf(first))
private val entry: Entry = Entry(index = index, term = one, payload = Payload.Command(data))
private val snapshot: Snapshot = Snapshot(index = index, term = one, membership = members, data = data)
private val third: NodeId = NodeId(3L)
private const val OVERHEAD: Long = 32L

private fun <T : Any> checkValue(value: T, same: T, different: T) {
    value shouldBe same
    value.hashCode() shouldBe same.hashCode()
    value shouldNotBe different
    value.equals(SECRET) shouldBe false
    value.toString() shouldNotContain SECRET
}

private fun running(): RaftStatus = RaftStatus(
    role = Role.Leader,
    term = one,
    leader = first,
    commit = index,
    applied = index,
    membership = members,
    failure = null,
)

private fun messagesOf(term: Term): List<Message> = listOf(
    Message.PreVote(from = first, to = second, term = term, lastIndex = index, lastTerm = one),
    Message.PreVoteResponse(from = first, to = second, term = term, isGranted = true),
    Message.Vote(from = first, to = second, term = term, lastIndex = index, lastTerm = one, isTransfer = false),
    Message.VoteResponse(from = first, to = second, term = term, isGranted = true),
    Message.Append(
        from = first,
        to = second,
        term = term,
        prevIndex = index,
        prevTerm = one,
        entries = listOf(entry),
        commit = index,
    ),
    Message.AppendResponse(from = first, to = second, term = term, isRejected = false, index = index, hint = index),
    Message.Heartbeat(from = first, to = second, term = term, commit = index, context = context),
    Message.HeartbeatResponse(from = first, to = second, term = term, context = context),
    Message.InstallSnapshot(from = first, to = second, term = term, snapshot = snapshot),
    Message.TimeoutNow(from = first, to = second, term = term),
    Message.ReadIndex(from = first, to = second, term = term, context = context),
    Message.ReadIndexResponse(from = first, to = second, term = term, context = context, index = index),
    Message.Propose(from = first, to = second, term = term, context = context, command = context),
    Message.ProposeResponse(
        from = first,
        to = second,
        term = term,
        context = context,
        index = index,
        isRejected = false,
    ),
)

class ModelTest : FunSpec({
    context("the numbers of Raft") {
        test("keep their ranges and their order") {
            checkValue(value = first, same = NodeId(1L), different = second)
            (first < second) shouldBe true
            checkValue(value = one, same = Term(1L), different = Term.ZERO)
            checkValue(value = index, same = LogIndex(1L), different = LogIndex.ZERO)
            listOf(
                first.toString(),
                one.toString(),
                index.toString(),
            ) shouldBe listOf("NodeId(1)", "Term(1)", "LogIndex(1)")
            shouldThrow<IllegalArgumentException> { NodeId(0L) }
            shouldThrow<IllegalArgumentException> { Term(-1L) }
            shouldThrow<IllegalArgumentException> { LogIndex(-1L) }
        }
    }

    context("the members") {
        test("change one at a time and refuse what does not fit") {
            val group = Membership(voters = setOf(first), learners = setOf(second))
            checkValue(
                value = group,
                same = Membership(voters = setOf(first), learners = setOf(second)),
                different = members,
            )
            group.members shouldBe setOf(first, second)
            group.quorum shouldBe 1
            group.accepts(MembershipChange.AddLearner(third)) shouldBe true
            group.accepts(MembershipChange.AddLearner(second)) shouldBe false
            group.accepts(MembershipChange.Promote(second)) shouldBe true
            group.accepts(MembershipChange.Promote(first)) shouldBe false
            group.accepts(MembershipChange.Remove(second)) shouldBe true
            group.accepts(MembershipChange.Remove(first)) shouldBe false
            group.accepts(MembershipChange.Remove(third)) shouldBe false
            group.after(MembershipChange.Promote(second)).voters shouldBe setOf(first, second)
            group.after(MembershipChange.AddLearner(third)).learners shouldBe setOf(second, third)
            group.after(MembershipChange.Remove(second)) shouldBe members
            group.after(MembershipChange.Remove(first)) shouldBe group
            val full = Membership((1L..Limits.MAX_MEMBERS.toLong()).map(::NodeId).toSet())
            full.accepts(MembershipChange.AddLearner(NodeId(Limits.MAX_MEMBERS + 1L))) shouldBe false
            shouldThrow<IllegalArgumentException> { Membership(voters = setOf(first), learners = setOf(first)) }
            shouldThrow<IllegalArgumentException> {
                Membership(
                    (0L..Limits.MAX_MEMBERS.toLong()).map { n -> NodeId(n + 1) }.toSet(),
                )
            }
            Membership.EMPTY.members shouldBe emptySet()
        }

        test("are changed by values that equal one another") {
            checkValue(
                value = MembershipChange.AddLearner(first),
                same = MembershipChange.AddLearner(first),
                different = MembershipChange.AddLearner(second),
            )
            checkValue(
                value = MembershipChange.Promote(first),
                same = MembershipChange.Promote(first),
                different = MembershipChange.Promote(second),
            )
            checkValue(
                value = MembershipChange.Remove(first),
                same = MembershipChange.Remove(first),
                different = MembershipChange.Remove(second),
            )
        }
    }

    context("an entry and what it carries") {
        test("equal another of the same content and never show a command") {
            checkValue(
                value = Payload.Command(data),
                same = Payload.Command(data),
                different = Payload.Command(ByteString()),
            )
            checkValue(
                value = Payload.Change(MembershipChange.Remove(first)),
                same = Payload.Change(MembershipChange.Remove(first)),
                different = Payload.Change(MembershipChange.Remove(second)),
            )
            checkValue(
                value = Payload.Members(members),
                same = Payload.Members(members),
                different = Payload.Members(Membership.EMPTY),
            )
            Payload.Empty.toString() shouldBe "Empty"
            checkValue(
                value = entry,
                same = Entry(index = index, term = one, payload = Payload.Command(data)),
                different = Entry(index = index, term = one, payload = Payload.Empty),
            )
            entry.size shouldBe data.size + OVERHEAD
            Entry(index = index, term = one, payload = Payload.Empty).size shouldBe OVERHEAD
            checkValue(
                value = snapshot,
                same = snapshot,
                different = Snapshot(index = index, term = Term.ZERO, membership = members, data = data),
            )
            checkValue(
                value = HardState.INITIAL,
                same = HardState(term = Term.ZERO, vote = null, commit = LogIndex.ZERO),
                different = HardState(term = one, vote = first, commit = index),
            )
        }
    }

    context("a message") {
        test("equals another of the same fields and never shows a command or a snapshot") {
            val messages = messagesOf(one)
            val later = messagesOf(Term(2L))
            val pairs = messages.zip(messagesOf(one))
            pairs.zip(later).forEach { (pair, different) ->
                val (message, same) = pair
                checkValue(value = message, same = same, different = different)
                message.from shouldBe first
                message.to shouldBe second
            }
        }
    }

    context("a failure and the status") {
        test("equal another of the same cause and name it") {
            checkValue(
                value = RaftFailure.NotLeader(first),
                same = RaftFailure.NotLeader(first),
                different = RaftFailure.NotLeader(null),
            )
            checkValue(
                value = RaftFailure.Failed("storage"),
                same = RaftFailure.Failed("storage"),
                different = RaftFailure.Failed("machine"),
            )
            val named = listOf(
                RaftFailure.TransferInProgress,
                RaftFailure.ChangePending,
                RaftFailure.InvalidChange,
                RaftFailure.TooLarge,
                RaftFailure.Dropped,
                RaftFailure.Indeterminate,
                RaftFailure.Stopped,
            )
            named.map(RaftFailure::toString) shouldBe
                listOf(
                    "TransferInProgress",
                    "ChangePending",
                    "InvalidChange",
                    "TooLarge",
                    "Dropped",
                    "Indeterminate",
                    "Stopped",
                )
            checkValue(value = running(), same = running(), different = RaftStatus.STOPPED)
            memoryStorage().toString() shouldBe "RaftStorage"
            RaftStatus.STOPPED.toString() shouldBe "RaftStatus(stopped, term=0, applied=0)"
        }
    }
})
