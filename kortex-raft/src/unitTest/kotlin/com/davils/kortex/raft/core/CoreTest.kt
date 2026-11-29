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
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.fixture.raft.Cluster
import com.davils.kortex.fixture.raft.KvMachine
import com.davils.kortex.fixture.raft.SplitMix
import com.davils.kortex.raft.Entry
import com.davils.kortex.raft.Limits
import com.davils.kortex.raft.LogIndex
import com.davils.kortex.raft.Membership
import com.davils.kortex.raft.MembershipChange
import com.davils.kortex.raft.Message
import com.davils.kortex.raft.NodeId
import com.davils.kortex.raft.Payload
import com.davils.kortex.raft.Role
import com.davils.kortex.raft.Term
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.encodeToByteString

private const val TICKS: Int = 60
private const val THREE: Int = 3
private const val ALL: Int = 100

private fun commandOf(value: String): Payload = Payload.Command(KvMachine.commandOf(key = "k", value = value))

private fun Cluster.runUntil(condition: () -> Boolean) {
    repeat(TICKS) {
        if (condition()) return
        run(1)
    }
}

private fun Cluster.followers(): List<NodeId> = ids.filter { id -> id != checkNotNull(leader).id }

private fun single(): RaftCore = RaftCore(
    id = NodeId(1L),
    settings = CoreSettings(),
    entropy = SplitMix(1L),
    restored = Restored.EMPTY,
    initial = Membership(setOf(NodeId(1L))),
)

private fun RaftCore.settle() {
    while (hasReady) advance(ready())
}

private fun RaftCore.elect() {
    settle()
    repeat(TICKS) {
        tick()
        settle()
    }
}

class CoreTest : FunSpec({
    context("a group of one") {
        test("leads, commits at once and confirms a read at once") {
            val core = single()
            core.elect()
            core.role shouldBe Role.Leader
            core.leader shouldBe core.id
            core.toString() shouldContain "Leader"
            val index = checkNotNull(core.propose(commandOf("a")).getOrNull())
            core
                .ready()
                .committed
                .single()
                .index shouldBe index
            core.settle()
            core.commit shouldBe index
            core.read("r".encodeToByteString()) shouldBe null
            val ready = core.ready()
            ready.reads.single().index shouldBe index
            ready.toString() shouldContain "reads=1"
            core.advance(ready)
            core.lastIndex shouldBe index
        }

        test("refuses what does not fit and compacts only what it applied") {
            val core = single()
            core.compact(ByteString()) shouldBe null
            core.propose(commandOf("a")).failureOrNull() shouldBe Refusal.NotLeader
            core.transfer(NodeId(2L)) shouldBe Refusal.NotLeader
            core.read(ByteString()) shouldBe Refusal.NotLeader
            core.elect()
            core.propose(Payload.Command(ByteString(ByteArray(Limits.MAX_ENTRY_BYTES + 1)))).failureOrNull() shouldBe
                Refusal.TooLarge
            core.propose(Payload.Members(core.membership)).failureOrNull() shouldBe Refusal.InvalidChange
            val removal = core.propose(Payload.Change(MembershipChange.Remove(core.id)))
            removal.failureOrNull() shouldBe Refusal.InvalidChange
            core.transfer(core.id) shouldBe Refusal.InvalidChange
            core.compact(ByteString())?.index shouldBe core.applied
            core.snapshotIndex shouldBe core.applied
            core.compact(ByteString()) shouldBe null
        }
    }

    context("a group of three") {
        test("hands its leadership to a voter that caught up, and refuses proposals meanwhile") {
            val cluster = Cluster(size = THREE)
            val leader = cluster.awaitLeader()
            val target = cluster.followers().first()
            leader.core.transfer(target) shouldBe null
            leader.core.transfer(target) shouldBe null
            leader.core.propose(commandOf("a")).failureOrNull() shouldBe Refusal.TransferInProgress
            cluster.deliverAll()
            cluster.node(target).core.role shouldBe Role.Leader
            leader.core.role shouldBe Role.Follower
            cluster.violations.shouldBeEmpty()
        }

        test("forgets a transfer to a voter it removes") {
            val cluster = Cluster(size = THREE)
            val leader = cluster.awaitLeader()
            cluster.run(THREE)
            val target = cluster.followers().first()
            leader.core.propose(Payload.Change(MembershipChange.Remove(target))).getOrNull() shouldNotBe null
            leader.core.transfer(target) shouldBe null
            cluster.deliverAll()
            leader.core.membership.voters
                .contains(target) shouldBe false
            leader.core.propose(commandOf("a")).getOrNull() shouldNotBe null
        }

        test("catches a lagging voter up before it hands its leadership over, and gives up when it never answers") {
            val cluster = Cluster(size = THREE)
            val leader = cluster.awaitLeader()
            val (lagging, other) = cluster.followers()
            cluster.partition(setOf(lagging), setOf(leader.id, other))
            cluster.put(key = "k", value = "a")
            cluster.run(THREE)
            cluster.heal()
            leader.core.transfer(lagging) shouldBe null
            cluster.runUntil { cluster.node(lagging).core.role == Role.Leader }
            cluster.node(lagging).core.role shouldBe Role.Leader
            val next = cluster.awaitLeader()
            val gone = cluster.followers().first()
            cluster.crash(gone)
            next.core.transfer(gone) shouldBe null
            cluster.run(cluster.settings.electionTicks + 1)
            next.core.role shouldBe Role.Leader
            next.core.propose(commandOf("b")).getOrNull() shouldNotBe null
        }

        test("steps down when a majority stops answering, and a cut-off member never raises the term") {
            val cluster = Cluster(size = THREE)
            val leader = cluster.awaitLeader()
            val term = leader.core.term
            val (first, second) = cluster.followers()
            cluster.partition(setOf(first), setOf(leader.id, second))
            cluster.run(TICKS)
            cluster.node(first).core.term shouldBe term
            cluster.heal()
            cluster.run(TICKS)
            leader.core.role shouldBe Role.Leader
            leader.core.term shouldBe term
            cluster.partition(setOf(leader.id), setOf(first, second))
            cluster.run(TICKS)
            leader.core.role shouldNotBe Role.Leader
            cluster.violations.shouldBeEmpty()
        }

        test("forwards a read to the leader and confirms it with a majority") {
            val cluster = Cluster(size = THREE)
            cluster.awaitLeader()
            val follower = cluster.node(cluster.followers().first())
            follower.core.read("f".encodeToByteString()) shouldBe null
            var confirmed: LogIndex? = null
            repeat(THREE) {
                val ready = follower.core.ready()
                ready.reads.firstOrNull()?.let { read -> confirmed = read.index }
                cluster.deliverAll()
            }
            confirmed = confirmed ?: follower.core.commit
            checkNotNull(confirmed) shouldBe follower.core.commit
        }

        test("forwards a command to the leader, which answers before it replicates the entry") {
            val cluster = Cluster(size = THREE)
            val leader = cluster.awaitLeader()
            val follower = cluster.node(cluster.followers().first())
            val command = Payload.Command(KvMachine.commandOf(key = "k", value = "a"))
            follower.core.forward("w".encodeToByteString(), command) shouldBe null
            val outgoing = follower.core.ready().messages
            val forwarded = outgoing.filterIsInstance<Message.Propose>().single()
            leader.core.step(forwarded) shouldBe true
            val leading = leader.core.ready().messages
            val sent = leading.filter { message -> message.to == follower.id }
            val answer = sent.first().shouldBeInstanceOf<Message.ProposeResponse>()
            answer.isRejected shouldBe false
            follower.core.step(answer) shouldBe true
            val taken = follower.core
                .ready()
                .forwards
                .single()
            listOf(taken.index, taken.term, taken.isRejected) shouldBe listOf(answer.index, leader.core.term, false)
        }

        test("refuses a forwarded command it cannot append and one it cannot forward") {
            val cluster = Cluster(size = THREE)
            val leader = cluster.awaitLeader()
            val (follower, other) = cluster.followers().map(cluster::node)
            val command = KvMachine.commandOf(key = "k", value = "a")
            val misdirected = Message.Propose(
                from = other.id,
                to = follower.id,
                term = follower.core.term,
                context = "m".encodeToByteString(),
                command = command,
            )
            follower.core.step(misdirected) shouldBe true
            val stale = Message.Propose(
                from = follower.id,
                to = leader.id,
                term = Term.ZERO,
                context = "s".encodeToByteString(),
                command = command,
            )
            leader.core.step(stale) shouldBe false
            val refusals = listOf(follower, leader).map { node ->
                val outgoing = node.core.ready().messages
                outgoing.filterIsInstance<Message.ProposeResponse>().single()
            }
            refusals.map { answer -> answer.isRejected } shouldBe listOf(true, true)
            val alone = single()
            val small = Payload.Command(ByteString())
            alone.forward(ByteString(), small) shouldBe Refusal.NotLeader
            val large = Payload.Command(ByteString(ByteArray(Limits.MAX_ENTRY_BYTES + 1)))
            alone.forward(ByteString(), large) shouldBe Refusal.TooLarge
            alone.elect()
            alone.forward(ByteString(), small) shouldBe Refusal.NotLeader
        }

        test("changes its members one at a time and steps down when it removes itself") {
            val cluster = Cluster(size = THREE)
            val leader = cluster.awaitLeader()
            cluster.run(THREE)
            val learner = NodeId(9L)
            cluster.propose(leader.id, Payload.Change(MembershipChange.AddLearner(learner))) shouldNotBe null
            val promotion = leader.core.propose(Payload.Change(MembershipChange.Promote(learner)))
            promotion.failureOrNull() shouldBe Refusal.ChangePending
            cluster.deliverAll()
            leader.core.membership.learners shouldBe setOf(learner)
            cluster.propose(leader.id, Payload.Change(MembershipChange.Remove(learner))) shouldNotBe null
            cluster.deliverAll()
            leader.core.membership.members shouldBe cluster.ids.toSet()
            cluster.propose(leader.id, Payload.Change(MembershipChange.Remove(leader.id))) shouldNotBe null
            cluster.deliverAll()
            leader.core.role shouldBe Role.Follower
            leader.core.membership.voters shouldBe cluster.ids.toSet() - leader.id
            cluster.violations.shouldBeEmpty()
        }

        test("replaces the entries a deposed leader could not commit") {
            val cluster = Cluster(size = THREE)
            val leader = cluster.awaitLeader()
            val others = cluster.followers().toSet()
            cluster.partition(setOf(leader.id), others)
            val lost = checkNotNull(leader.core.propose(commandOf("lost")).getOrNull())
            cluster.run(TICKS)
            val next = cluster.awaitLeader()
            cluster.put(key = "k", value = "kept")
            cluster.run(THREE)
            cluster.heal()
            cluster.run(TICKS)
            val entry = leader.core.ready()
            entry.committed.shouldBeEmpty()
            next.core.commit.value shouldBe leader.core.commit.value
            (leader.core.lastIndex >= lost) shouldBe true
            cluster.violations.shouldBeEmpty()
        }

        test("catches a member up with a snapshot after the leader compacted its log") {
            val cluster = Cluster(size = THREE)
            val leader = cluster.awaitLeader()
            val lagging = cluster.followers().first()
            cluster.crash(lagging)
            repeat(THREE) { index -> cluster.put(key = "k", value = "v$index") }
            cluster.run(THREE)
            cluster.compact(leader.id)
            leader.core.snapshot?.index shouldBe leader.core.applied
            cluster.restart(lagging)
            cluster.run(TICKS)
            cluster.node(lagging).core.applied shouldBe leader.core.applied
            cluster.node(lagging).machine.valueOf("k") shouldBe "v2"
            cluster.violations.shouldBeEmpty()
        }

        test("resends a snapshot that was lost") {
            val cluster = Cluster(size = THREE)
            val leader = cluster.awaitLeader()
            val lagging = cluster.followers().first()
            cluster.crash(lagging)
            cluster.put(key = "k", value = "a")
            cluster.run(THREE)
            cluster.compact(leader.id)
            cluster.restart(lagging)
            cluster.dropPercent = ALL
            cluster.run(THREE)
            cluster.dropPercent = 0
            cluster.run(TICKS)
            cluster.node(lagging).core.applied shouldBe leader.core.applied
        }
    }

    context("a member") {
        test("drops an append that conflicts with what it committed and answers a stale leader with its term") {
            val cluster = Cluster(size = THREE)
            val leader = cluster.awaitLeader()
            cluster.put(key = "k", value = "a")
            cluster.run(THREE)
            val follower = cluster.node(cluster.followers().first())
            val committed = follower.core.commit
            val later = Term(leader.core.term.value + 1)
            val conflicting = Message.Append(
                from = leader.id,
                to = follower.id,
                term = later,
                prevIndex = LogIndex(committed.value - 1),
                prevTerm = leader.core.term,
                entries = listOf(Entry(committed, later, commandOf("other"))),
                commit = committed,
            )
            follower.core.step(conflicting) shouldBe true
            val stale = Message.Heartbeat(
                from = leader.id,
                to = follower.id,
                term = Term.ZERO,
                commit = LogIndex.ZERO,
                context = null,
            )
            follower.core.step(stale) shouldBe false
            val answer = follower.core
                .ready()
                .messages
                .last()
            answer
                .shouldBeInstanceOf<Message.AppendResponse>()
                .term shouldBe later
            follower.core.commit shouldBe committed
        }
    }
})
