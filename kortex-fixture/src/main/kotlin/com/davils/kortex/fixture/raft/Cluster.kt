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

package com.davils.kortex.fixture.raft

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.raft.Entry
import com.davils.kortex.raft.LogIndex
import com.davils.kortex.raft.Membership
import com.davils.kortex.raft.Message
import com.davils.kortex.raft.NodeId
import com.davils.kortex.raft.Payload
import com.davils.kortex.raft.Role
import com.davils.kortex.raft.Term
import com.davils.kortex.raft.core.CoreSettings
import com.davils.kortex.raft.core.Forward
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.encodeToByteString

public class Cluster(
    size: Int,
    private val random: SplitMix = SplitMix(1L),
    public val settings: CoreSettings = CoreSettings(),
    private val maxDelay: Int = 3,
) {
    private val inFlight: MutableList<Pair<Long, Message>> = mutableListOf()
    private val groups: MutableMap<NodeId, Int> = hashMapOf()
    private val leaders: MutableMap<Term, NodeId> = hashMapOf()
    private val applied: MutableMap<LogIndex, Entry> = hashMapOf()
    private val pendingWrites: MutableMap<Pair<NodeId, LogIndex>, Pair<Term, Operation>> = hashMapOf()
    private val pendingReads: MutableMap<ByteString, Pair<NodeId, Operation>> = hashMapOf()
    private val pendingForwards: MutableMap<ByteString, Pair<NodeId, Operation>> = hashMapOf()
    private val waitingReads: MutableList<Triple<NodeId, LogIndex, Operation>> = mutableListOf()
    private var reads: Long = 0L
    private var forwards: Long = 0L

    public val ids: List<NodeId> = (1..size).map { number -> NodeId(number.toLong()) }

    public val nodes: Map<NodeId, SimNode> = ids.associateWith { id ->
        SimNode(id = id, settings = settings, seed = random.nextLong(), initial = Membership(ids.toSet()))
    }

    public val violations: MutableList<String> = mutableListOf()

    public val history: MutableList<Operation> = mutableListOf()

    public var dropPercent: Int = 0

    public var duplicatePercent: Int = 0

    public var now: Long = 0L
        private set

    public val leader: SimNode?
        get() {
            val leading = nodes.values.filter { node -> node.isUp && node.core.role == Role.Leader }
            return leading.maxByOrNull { node -> node.core.term }
        }

    public fun node(id: NodeId): SimNode = nodes.getValue(id)

    public fun tick(id: NodeId) {
        val node = node(id)
        if (!node.isUp) return
        node.core.tick()
        process(node)
    }

    public fun tickAll() {
        ids.forEach(::tick)
    }

    public fun deliverDue() {
        now += 1
        val due = inFlight.filter { (at, _) -> at <= now }
        inFlight.removeAll(due)
        random.shuffled(due).forEach { (_, message) -> deliver(message) }
    }

    public fun deliverAll() {
        repeat(MAX_ROUNDS) {
            if (inFlight.isEmpty()) return
            now += maxDelay
            deliverDue()
        }
    }

    public fun run(ticks: Int) {
        repeat(ticks) {
            tickAll()
            repeat(maxDelay) { deliverDue() }
        }
    }

    public fun awaitLeader(maxTicks: Int = MAX_TICKS): SimNode {
        repeat(maxTicks) {
            leader?.let { found -> return found }
            run(1)
        }
        return checkNotNull(leader) { "No leader was elected" }
    }

    public fun crash(id: NodeId) {
        node(id).crash()
        inFlight.removeAll { (_, message) -> message.to == id }
        pendingReads.entries.removeAll { (_, read) -> read.first == id }
        pendingForwards.entries.removeAll { (_, forward) -> forward.first == id }
        waitingReads.removeAll { (node, _, _) -> node == id }
    }

    public fun restart(id: NodeId) {
        node(id).restart()
        process(node(id))
    }

    public fun partition(vararg parts: Set<NodeId>) {
        groups.clear()
        parts.forEachIndexed { index, part -> part.forEach { id -> groups[id] = index } }
    }

    public fun heal() {
        groups.clear()
    }

    public fun put(key: String, value: String, via: NodeId? = null): Operation? {
        val chosen = via?.let(::node)
        val target = chosen?.takeIf { node -> node.isUp } ?: leader.takeIf { via == null }
        return target?.let { node -> putOn(node, key, value) }
    }

    public fun get(key: String): Operation? = leader?.let { node -> getOn(node, key) }

    private fun putOn(node: SimNode, key: String, value: String): Operation? {
        val command = Payload.Command(KvMachine.commandOf(key = key, value = value))
        val index = node.core.propose(command).getOrNull()
        forwards += 1
        val context = "write-$forwards".encodeToByteString()
        val isTaken = index != null || node.core.forward(context, command) == null
        if (!isTaken) return null
        val operation = Operation(key = key, isWrite = true, invoked = now)
        operation.value = value
        history += operation
        index?.let { found -> pendingWrites[node.id to found] = node.core.term to operation }
        if (index == null) pendingForwards[context] = node.id to operation
        process(node)
        return operation
    }

    private fun getOn(node: SimNode, key: String): Operation? {
        reads += 1
        val context = "read-$reads".encodeToByteString()
        if (node.core.read(context) != null) return null
        val operation = Operation(key = key, isWrite = false, invoked = now)
        history += operation
        pendingReads[context] = node.id to operation
        process(node)
        return operation
    }

    public fun compact(id: NodeId) {
        val node = node(id)
        if (!node.isUp) return
        val snapshot = node.core.compact(node.machine.snapshot()) ?: return
        node.compacted(snapshot)
    }

    public fun propose(id: NodeId, payload: Payload): LogIndex? {
        val node = node(id)
        val index = node.core.propose(payload).getOrNull()
        process(node)
        return index
    }

    private fun deliver(message: Message) {
        val receiver = nodes[message.to]?.takeIf { node -> node.isUp } ?: return
        val isCut = groups.isNotEmpty() && groups[message.from] != groups[message.to]
        if (isCut || random.chance(dropPercent)) return
        receiver.core.step(message)
        process(receiver)
    }

    private fun process(node: SimNode) {
        while (node.isUp && node.core.hasReady) {
            val ready = node.core.ready()
            val appliedBefore = node.core.applied
            node.keep(ready)
            ready.messages.forEach(::send)
            ready.snapshot?.let { snapshot -> node.machine.restore(snapshot.data) }
            ready.forwards.forEach { answer -> taken(node, answer, appliedBefore) }
            ready.committed.forEach { entry -> applyEntry(node, entry) }
            ready.reads.forEach { read -> waitForRead(node, read.context, read.index) }
            node.core.advance(ready)
            observe(node)
            completeReads()
        }
    }

    private fun send(message: Message) {
        val at = now + 1 + random.nextInt(maxDelay)
        inFlight += at to message
        if (random.chance(duplicatePercent)) inFlight += at + 1 to message
    }

    private fun applyEntry(node: SimNode, entry: Entry) {
        val known = applied.putIfAbsent(entry.index, entry)
        if (known != null && known != entry) violations += "${node.id} applied $entry where $known was applied"
        val command = (entry.payload as? Payload.Command)?.data
        command?.let(node.machine::apply)
        val pending = pendingWrites.remove(node.id to entry.index) ?: return
        val (term, operation) = pending
        val isOurs = entry.term == term &&
            command == KvMachine.commandOf(
                key = operation.key,
                value = checkNotNull(operation.value),
            )
        operation.isFailed = !isOurs
        operation.completed = now
    }

    private fun taken(node: SimNode, answer: Forward, applied: LogIndex) {
        val (_, operation) = pendingForwards.remove(answer.context) ?: return
        if (answer.isRejected) operation.isFailed = true
        if (answer.isRejected) operation.completed = now
        val isOpen = answer.isRejected || answer.index <= applied
        if (!isOpen) pendingWrites[node.id to answer.index] = answer.term to operation
    }

    private fun waitForRead(node: SimNode, context: ByteString, index: LogIndex) {
        val (_, operation) = pendingReads.remove(context) ?: return
        waitingReads += Triple(node.id, index, operation)
    }

    private fun completeReads() {
        val done = waitingReads.filter { (id, index, _) -> node(id).core.applied >= index }
        waitingReads.removeAll(done)
        done.forEach { (id, _, operation) ->
            operation.value = node(id).machine.valueOf(operation.key)
            operation.completed = now
        }
    }

    private fun observe(node: SimNode) {
        if (node.core.role != Role.Leader) return
        val known = leaders.putIfAbsent(node.core.term, node.id)
        if (known != null && known != node.id) violations += "${node.id} and $known both led ${node.core.term}"
    }

    private companion object {
        private const val MAX_ROUNDS: Int = 1_000
        private const val MAX_TICKS: Int = 200
    }
}
