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

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.raft.fixture.Broken
import com.davils.kortex.raft.fixture.Group
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.encodeToByteString

private const val FIRST_COMMAND: Long = 3L
private const val LAST_COMMAND: Long = 6L

private val ids: List<NodeId> = (1L..3L).map(::NodeId)
private val members: Membership = Membership(ids.toSet())

private fun textOf(bytes: ByteString?): String? = bytes?.run { toByteArray().decodeToString() }

@OptIn(ExperimentalCoroutinesApi::class)
class RaftNodeTest : FunSpec({
    context("a group of three") {
        test("elects a leader, applies a command everywhere and answers with the result") {
            runTest {
                val group = Group(backgroundScope, StandardTestDispatcher(testScheduler))
                ids.forEach { id -> group.add(id, members).start() }
                val leader = group.leader()
                textOf(leader.propose("a".encodeToByteString()).getOrNull()) shouldBe "ok:a"
                ids.forEach { id -> group.awaitApplied(id, FIRST_COMMAND.toInt()) }
                ids.forEach { id -> group.machines.getValue(id).applied shouldBe listOf("a") }
                val follower = group.nodes.values.first { node -> node != leader }
                textOf(follower.propose("b".encodeToByteString()).getOrNull()) shouldBe "ok:b"
                leader.read().getOrNull() shouldBe LogIndex(FIRST_COMMAND + 1)
                follower.read().getOrNull() shouldBe LogIndex(FIRST_COMMAND + 1)
                ids.forEach { id -> group.nodes.getValue(id).stop() }
            }
        }

        test("changes its members one at a time and hands its leadership over") {
            runTest {
                val group = Group(backgroundScope, StandardTestDispatcher(testScheduler))
                ids.forEach { id -> group.add(id, members).start() }
                val leader = group.leader()
                val newcomer = NodeId(4L)
                group.add(newcomer, Membership.EMPTY).start()
                val joined = leader.change(MembershipChange.AddLearner(newcomer)).getOrNull()
                checkNotNull(joined).learners shouldBe setOf(newcomer)
                leader.change(MembershipChange.AddLearner(newcomer)).failureOrNull() shouldBe RaftFailure.InvalidChange
                val promoted = checkNotNull(leader.change(MembershipChange.Promote(newcomer)).getOrNull())
                promoted.voters shouldBe ids.toSet() + newcomer
                group.nodes
                    .getValue(newcomer)
                    .status
                    .first { status -> status.membership == promoted }
                val successor = ids.first { id -> id != leader.id }
                leader.transfer(successor) shouldBe Outcome.Success(Unit)
                group.nodes
                    .getValue(successor)
                    .status
                    .first { status -> status.role == Role.Leader }
                val stale = leader.transfer(leader.id).failureOrNull()
                stale.shouldBeInstanceOf<RaftFailure.NotLeader>()
                val current = group.leader()
                val removed = current.change(MembershipChange.Remove(newcomer)).getOrNull()
                checkNotNull(removed).voters shouldBe ids.toSet()
            }
        }

        test("compacts its log and catches a member up with a snapshot") {
            runTest {
                val group = Group(backgroundScope, StandardTestDispatcher(testScheduler))
                ids.forEach { id -> group.add(id, members) { snapshotEvery = 2L }.start() }
                val leader = group.leader()
                val lagging = ids.first { id -> id != leader.id }
                group.cut += lagging
                listOf("a", "b", "c", "d").forEach { command -> leader.propose(command.encodeToByteString()) }
                group.cut.clear()
                group.awaitApplied(lagging, LAST_COMMAND.toInt())
                group.machines.getValue(lagging).restores shouldBe 1
                group.machines.getValue(lagging).applied shouldBe listOf("a", "b", "c", "d")
            }
        }

        test("starts again from what its storage kept") {
            runTest {
                val dispatcher = StandardTestDispatcher(testScheduler)
                val group = Group(backgroundScope, dispatcher)
                ids.forEach { id -> group.add(id, members).start() }
                val leader = group.leader()
                leader.propose("a".encodeToByteString())
                val restarted = ids.first { id -> id != leader.id }
                group.awaitApplied(restarted, FIRST_COMMAND.toInt())
                group.nodes.getValue(restarted).stop()
                group.add(restarted, members).start() shouldBe Outcome.Success(Unit)
                group.awaitApplied(restarted, FIRST_COMMAND.toInt())
                group.machines.getValue(restarted).applied shouldBe listOf("a")
            }
        }
    }

    context("a node") {
        test("that stopped refuses every call") {
            runTest {
                val group = Group(backgroundScope, StandardTestDispatcher(testScheduler))
                val node = group.add(NodeId(1L), Membership(setOf(NodeId(1L))))
                node.start()
                node.start() shouldBe Outcome.Success(Unit)
                group.leader()
                node.stop()
                node.propose("a".encodeToByteString()).failureOrNull() shouldBe RaftFailure.Stopped
                node.read().failureOrNull() shouldBe RaftFailure.Stopped
                node.receive(Message.TimeoutNow(from = NodeId(2L), to = node.id, term = Term.ZERO)) shouldBe false
                node.status.value.role shouldBe null
                node.toString() shouldBe "RaftNode(1)"
            }
        }

        test("stops when its state machine fails") {
            runTest {
                val group = Group(backgroundScope, StandardTestDispatcher(testScheduler))
                val node = group.add(NodeId(1L), Membership(setOf(NodeId(1L)))) { machine = Broken() }
                node.start()
                group.leader()
                node.propose("a".encodeToByteString()).failureOrNull() shouldBe RaftFailure.Failed("machine")
                node.status.first { status -> status.failure != null }.failure shouldBe RaftFailure.Failed("machine")
            }
        }
    }
})
