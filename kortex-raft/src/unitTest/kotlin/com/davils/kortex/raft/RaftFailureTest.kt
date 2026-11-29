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

import com.davils.kore.core.outcome.failureOrNull
import com.davils.kortex.raft.fixture.Broken
import com.davils.kortex.raft.fixture.Group
import com.davils.kortex.raft.fixture.Unrestorable
import com.davils.kortex.raft.fixture.Unsnapshottable
import com.davils.kortex.raft.fixture.flakyStorage
import com.davils.kortex.raft.fixture.snapshottedStorage
import com.davils.kortex.raft.fixture.unreadableStorage
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.io.bytestring.encodeToByteString

private const val STORAGE: String = "storage"
private const val MACHINE: String = "machine"
private const val WRITES: Int = 3

private val ids: List<NodeId> = (1L..3L).map(::NodeId)
private val members: Membership = Membership(ids.toSet())
private val alone: Membership = Membership(setOf(NodeId(1L)))

@OptIn(ExperimentalCoroutinesApi::class)
class RaftFailureTest : FunSpec({
    context("a node") {
        test("does not start when its storage cannot be read or its snapshot not restored") {
            runTest {
                val group = Group(backgroundScope, StandardTestDispatcher(testScheduler))
                val unreadable = group.add(NodeId(1L), alone) { storage = unreadableStorage() }
                unreadable.start().failureOrNull() shouldBe RaftFailure.Failed(STORAGE)
                val unrestorable = group.add(NodeId(2L), alone) {
                    storage = snapshottedStorage(alone)
                    machine = Broken()
                }
                unrestorable.start().failureOrNull() shouldBe RaftFailure.Failed(MACHINE)
            }
        }

        test("starts from a kept snapshot, stops before it started and fails a change it never applied") {
            runTest {
                val group = Group(backgroundScope, StandardTestDispatcher(testScheduler))
                val restored = group.add(NodeId(1L), alone) { storage = snapshottedStorage(alone) }
                restored.stop()
                restored.start().failureOrNull() shouldBe null
                group.machines.getValue(NodeId(1L)).restores shouldBe 1
                ids.forEach { id -> group.add(id, members).start() }
                val leader = group.leader()
                group.cut += leader.id
                val change = async { leader.change(MembershipChange.AddLearner(NodeId(9L))) }
                delay(Group.TICK)
                leader.stop()
                change.await().failureOrNull() shouldBe RaftFailure.Stopped
            }
        }

        test("stops when its state machine cannot restore a snapshot from the leader") {
            runTest {
                val group = Group(backgroundScope, StandardTestDispatcher(testScheduler))
                val lagging = ids.last()
                ids.forEach { id ->
                    val node = group.add(id, members) {
                        snapshotEvery = 1L
                        if (id == lagging) machine = Unrestorable()
                    }
                    node.start()
                }
                group.cut += lagging
                val elected = group.leader()
                repeat(WRITES) { elected.propose("a".encodeToByteString()) }
                group.cut.clear()
                val failed = group.nodes
                    .getValue(lagging)
                    .status
                    .first { status -> status.failure != null }
                failed.failure shouldBe RaftFailure.Failed(MACHINE)
            }
        }

        test("stops when it cannot keep its entries") {
            runTest {
                val group = Group(backgroundScope, StandardTestDispatcher(testScheduler))
                val (storage, flaky) = flakyStorage()
                val node = group.add(NodeId(1L), alone) { this.storage = storage }
                node.start()
                group.leader()
                flaky.isBroken = true
                node.propose("a".encodeToByteString()).failureOrNull() shouldBe RaftFailure.Failed(STORAGE)
            }
        }

        test("keeps running when its state machine cannot take a snapshot") {
            runTest {
                val group = Group(backgroundScope, StandardTestDispatcher(testScheduler))
                val node = group.add(NodeId(1L), alone) {
                    snapshotEvery = 1L
                    machine = Unsnapshottable()
                }
                node.start()
                group.leader()
                node.propose("a".encodeToByteString()).failureOrNull() shouldBe null
            }
        }

        test("drops a read that the leader never confirms, and refuses one without a leader") {
            runTest {
                val group = Group(backgroundScope, StandardTestDispatcher(testScheduler))
                val pair = Membership(setOf(NodeId(1L), NodeId(2L)))
                val first = group.add(NodeId(1L), pair)
                first.read().failureOrNull() shouldBe RaftFailure.Stopped
                group.nodes.values.forEach { node -> node.start() }
                first.read().failureOrNull() shouldBe RaftFailure.NotLeader(null)
                first.propose("a".encodeToByteString()).failureOrNull() shouldBe RaftFailure.NotLeader(null)
                group.add(NodeId(2L), pair).start()
                val leader = group.leader()
                val follower = group.nodes.values.first { node -> node != leader }
                group.cut += leader.id
                follower.read().failureOrNull() shouldBe RaftFailure.Dropped
            }
        }

        test("stops when it cannot drop what a snapshot replaced, and fails a change it never applied") {
            runTest {
                val group = Group(backgroundScope, StandardTestDispatcher(testScheduler))
                val (storage, flaky) = flakyStorage()
                val node = group.add(NodeId(1L), alone) {
                    this.storage = storage
                    snapshotEvery = 1L
                }
                node.start()
                group.leader()
                flaky.isCompactBroken = true
                node.propose("a".encodeToByteString())
                node.status.first { status -> status.failure != null }.failure shouldBe RaftFailure.Failed(STORAGE)
                node.change(MembershipChange.AddLearner(NodeId(2L))).failureOrNull() shouldBe RaftFailure.Stopped
            }
        }

        test("cannot tell whether a forwarded command took effect when its leader never answers") {
            runTest {
                val group = Group(backgroundScope, StandardTestDispatcher(testScheduler))
                ids.forEach { id -> group.add(id, members).start() }
                val leader = group.leader()
                group.cut += leader.id
                val follower = group.nodes.values.first { node -> node != leader }
                follower.propose("lost".encodeToByteString()).failureOrNull() shouldBe RaftFailure.Indeterminate
            }
        }

        test("drops a forwarded command its leader refuses while it hands its leadership over") {
            runTest {
                val group = Group(backgroundScope, StandardTestDispatcher(testScheduler))
                ids.forEach { id -> group.add(id, members).start() }
                val leader = group.leader()
                val (lagging, follower) = group.nodes.values.filter { node -> node != leader }
                group.cut += lagging.id
                leader.propose("a".encodeToByteString())
                val transfer = async { leader.transfer(lagging.id) }
                delay(Group.TICK)
                follower.propose("b".encodeToByteString()).failureOrNull() shouldBe RaftFailure.Dropped
                group.cut.clear()
                transfer.await()
            }
        }

        test("drops a read whose leader is gone and an entry a later leader replaced") {
            runTest {
                val group = Group(backgroundScope, StandardTestDispatcher(testScheduler))
                ids.forEach { id -> group.add(id, members).start() }
                val leader = group.leader()
                group.cut += leader.id
                val follower = group.nodes.values.first { node -> node != leader }
                follower.read().failureOrNull() shouldBe RaftFailure.Dropped
                val lost = async { leader.propose("lost".encodeToByteString()) }
                delay(Group.TICK)
                val next = group.leader()
                next.propose("kept".encodeToByteString())
                group.cut.clear()
                lost.await().failureOrNull() shouldBe RaftFailure.Dropped
            }
        }

        test("cannot tell whether an entry took effect when it learns the state from a snapshot") {
            runTest {
                val group = Group(backgroundScope, StandardTestDispatcher(testScheduler))
                ids.forEach { id -> group.add(id, members) { snapshotEvery = 1L }.start() }
                val leader = group.leader()
                group.cut += leader.id
                val lost = async { leader.propose("lost".encodeToByteString()) }
                delay(Group.TICK)
                val next = group.leader()
                repeat(WRITES) { next.propose("kept".encodeToByteString()) }
                group.cut.clear()
                lost.await().failureOrNull() shouldBe RaftFailure.Indeterminate
                leader.status.first { status -> status.role == Role.Follower }
            }
        }
    }
})
