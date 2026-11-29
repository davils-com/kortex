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
import com.davils.kore.core.failure.attempted
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.random.Entropy
import com.davils.kortex.raft.Entry
import com.davils.kortex.raft.LogIndex
import com.davils.kortex.raft.Membership
import com.davils.kortex.raft.Payload
import com.davils.kortex.raft.RaftConfiguration
import com.davils.kortex.raft.RaftFailure
import com.davils.kortex.raft.RaftStatus
import com.davils.kortex.raft.core.CoreSettings
import com.davils.kortex.raft.core.RaftCore
import com.davils.kortex.raft.core.Ready
import com.davils.kortex.raft.core.Restored
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.io.bytestring.ByteString

private const val CONTEXT_BYTES: Int = 16

internal class Driver(
    private val configuration: RaftConfiguration,
    private val scope: CoroutineScope,
    private val dispatcher: CoroutineDispatcher,
    private val entropy: Entropy,
) {
    private val events: Channel<Event> = Channel(configuration.inboxCapacity)
    private val state: MutableStateFlow<RaftStatus> = MutableStateFlow(RaftStatus.STOPPED)
    private val proposals: MutableMap<Long, Pending> = hashMapOf()
    private val reads: MutableMap<ByteString, PendingRead> = hashMapOf()
    private val forwards: Forwards = Forwards(entropy = entropy, expiry = configuration.electionTicks * 2)
    private val confirmed: MutableList<Pair<Long, PendingRead>> = mutableListOf()
    private var jobs: List<Job> = emptyList()
    private var failure: RaftFailure? = null
    private var seenTerm: Long = 0L

    val status: StateFlow<RaftStatus> = state

    fun offer(event: Event): Boolean = events.trySend(event).isSuccess

    suspend fun submit(event: Event): Boolean = jobs.isNotEmpty() && attempted { events.send(event) }.isSuccess

    suspend fun start(): Outcome<Unit, RaftFailure> {
        if (jobs.isNotEmpty()) return Outcome.Success(Unit)
        val loaded = attempted { restored() }
        return loaded.fold(
            onSuccess = { found -> started(found) },
            onFailure = { Outcome.Failure(RaftFailure.Failed(STORAGE)) },
        )
    }

    private suspend fun started(loaded: Restored): Outcome<Unit, RaftFailure> {
        val core = RaftCore(
            id = configuration.id,
            settings = CoreSettings(
                electionTicks = configuration.electionTicks,
                heartbeatTicks = configuration.heartbeatTicks,
            ),
            entropy = entropy,
            restored = loaded,
            initial = configuration.members,
        )
        val snapshot = loaded.snapshot?.data
        val isRestored = snapshot == null || attempted { configuration.machine.restore(snapshot) }.isSuccess
        if (isRestored) {
            seenTerm = core.term.value
            publish(core)
            jobs = listOf(scope.launch(dispatcher) { run(core) }, scope.launch(dispatcher) { ticking() })
        }
        return Outcome.Success(Unit).takeIf { isRestored } ?: Outcome.Failure(RaftFailure.Failed(MACHINE))
    }

    suspend fun stop() {
        events.close()
        jobs.firstOrNull()?.join()
    }

    private suspend fun restored(): Restored {
        val storage = configuration.storage
        return Restored(
            hardState = storage.hardState.read(),
            snapshot = storage.snapshots.read(),
            entries = storage.log.read(),
        )
    }

    private suspend fun ticking() {
        while (true) {
            delay(configuration.tick)
            if (events.trySend(Event.Tick).isClosed) return
        }
    }

    private suspend fun run(core: RaftCore) {
        try {
            for (event in events) {
                handle(core, event)
                drain(core)
                observe(core)
                if (event == Event.Stop || failure != null) break
            }
        } finally {
            events.close()
            jobs.forEach(Job::cancel)
            val ended = failure ?: RaftFailure.Stopped
            proposals.values.forEach { pending -> pending.fail(ended) }
            reads.values.forEach { read -> read.done.complete(Outcome.Failure(ended)) }
            forwards.failAll(ended)
            confirmed.forEach { (_, read) -> read.done.complete(Outcome.Failure(ended)) }
            state.value = statusOf(core, isRunning = false)
        }
    }

    private fun handle(core: RaftCore, event: Event) {
        when (event) {
            Event.Tick -> {
                tick(core)
            }

            Event.Stop -> {
                publish(core)
            }

            is Event.Received -> {
                core.step(event.message)
            }

            is Event.Propose -> {
                propose(core, event)
            }

            is Event.Change -> {
                change(core, event)
            }

            is Event.Read -> {
                read(core, event)
            }

            is Event.Transfer -> {
                val refusal = core.transfer(event.to)
                val outcome = refusal?.let { found ->
                    Outcome.Failure(
                        failureOf(found, core.leader),
                    )
                } ?: Outcome.Success(Unit)
                event.done.complete(outcome)
            }
        }
    }

    private fun tick(core: RaftCore) {
        core.tick()
        val expired = reads.filterValues { read ->
            read.ticks += 1
            read.ticks > configuration.electionTicks * 2
        }
        expired.forEach { (context, read) ->
            reads.remove(context)
            read.done.complete(Outcome.Failure(RaftFailure.Dropped))
        }
        forwards.tick()
    }

    private fun propose(core: RaftCore, event: Event.Propose) {
        when (val outcome = core.propose(event.payload)) {
            is Outcome.Success -> proposals[outcome.value.value] = Pending(
                term = core.term.value,
                command = event.done,
                change = null,
            )

            is Outcome.Failure -> forwards.forward(core, event, outcome.failure)
        }
    }

    private fun change(core: RaftCore, event: Event.Change) {
        when (val outcome = core.propose(event.payload)) {
            is Outcome.Success -> proposals[outcome.value.value] = Pending(
                term = core.term.value,
                command = null,
                change = event.done,
            )

            is Outcome.Failure -> event.done.complete(Outcome.Failure(failureOf(outcome.failure, core.leader)))
        }
    }

    private fun read(core: RaftCore, event: Event.Read) {
        val context = ByteString(entropy.nextBytes(CONTEXT_BYTES))
        val refusal = core.read(context)
        if (refusal != null) event.done.complete(Outcome.Failure(failureOf(refusal, core.leader)))
        if (refusal == null) reads[context] = PendingRead(event.done)
    }

    private suspend fun drain(core: RaftCore) {
        while (failure == null && core.hasReady) step(core, core.ready())
    }

    private suspend fun step(core: RaftCore, ready: Ready) {
        val appliedBefore = core.applied.value
        if (!persist(ready)) return fail(STORAGE)
        ready.messages.forEach { message -> attempted { configuration.transport.send(message) } }
        val results = applied(ready) ?: return fail(MACHINE)
        ready.reads.forEach { read ->
            val pending = reads.remove(read.context)
            pending?.let { found -> confirmed += read.index.value to found }
        }
        ready.forwards.forEach { answer ->
            forwards.taken(
                answer = answer,
                applied = appliedBefore,
                proposals = proposals,
            )
        }
        core.advance(ready)
        complete(core, ready.committed, results)
        maybeSnapshot(core)
    }

    private suspend fun persist(ready: Ready): Boolean {
        val storage = configuration.storage
        val outcome = attempted {
            ready.snapshot?.let { snapshot ->
                storage.snapshots.write(snapshot)
                storage.log.compact(snapshot.index)
            }
            if (ready.entries.isNotEmpty()) storage.log.write(ready.entries)
            ready.hardState?.let { hardState -> storage.hardState.write(hardState) }
        }
        return outcome.isSuccess
    }

    private suspend fun applied(ready: Ready): Map<Long, ByteString>? {
        val snapshot = ready.snapshot ?: return applyAll(ready.committed)
        val outcome = attempted { configuration.machine.restore(snapshot.data) }
        val covered = proposals.filterKeys { index -> index <= snapshot.index.value }
        covered.forEach { (index, pending) ->
            proposals.remove(index)
            pending.fail(RaftFailure.Indeterminate)
        }
        return outcome.getOrNull()?.let { applyAll(ready.committed) }
    }

    private suspend fun applyAll(entries: List<Entry>): Map<Long, ByteString>? {
        val results = hashMapOf<Long, ByteString>()
        for (entry in entries) {
            val command = (entry.payload as? Payload.Command)?.data
            val applied = command?.let { data ->
                attempted {
                    configuration.machine.apply(
                        entry.index,
                        data,
                    )
                }.getOrNull() ?: return null
            }
            results[entry.index.value] = applied ?: ByteString()
        }
        return results
    }

    private fun complete(core: RaftCore, committed: List<Entry>, results: Map<Long, ByteString>) {
        committed.forEach { entry ->
            val pending = proposals.remove(entry.index.value) ?: return@forEach
            val isOurs = entry.term.value == pending.term
            if (!isOurs) pending.fail(RaftFailure.Dropped)
            if (isOurs) settle(pending, results.getValue(entry.index.value), core.membership)
        }
        val applied = core.applied.value
        val due = confirmed.filter { (index, _) -> index <= applied }
        confirmed.removeAll(due)
        due.forEach { (index, read) -> read.done.complete(Outcome.Success(LogIndex(index))) }
    }

    private fun settle(pending: Pending, result: ByteString, membership: Membership) {
        pending.command?.complete(Outcome.Success(result))
        pending.change?.complete(Outcome.Success(membership))
    }

    private suspend fun maybeSnapshot(core: RaftCore) {
        val isDue = core.applied.value - core.snapshotIndex.value >= configuration.snapshotEvery
        if (!isDue) return
        val data = attempted { configuration.machine.snapshot() }.getOrNull()
        val snapshot = data?.let(core::compact) ?: return
        val stored = attempted {
            configuration.storage.snapshots.write(snapshot)
            configuration.storage.log.compact(snapshot.index)
        }
        if (stored.isFailure) fail(STORAGE)
    }

    private fun observe(core: RaftCore) {
        val isTermChanged = core.term.value != seenTerm
        seenTerm = core.term.value
        if (isTermChanged) {
            reads.values.forEach { read -> read.done.complete(Outcome.Failure(RaftFailure.Dropped)) }
            reads.clear()
        }
        publish(core)
    }

    private fun publish(core: RaftCore) {
        state.value = statusOf(core, isRunning = true)
    }

    private fun statusOf(core: RaftCore, isRunning: Boolean): RaftStatus = RaftStatus(
        role = core.role.takeIf { isRunning },
        term = core.term,
        leader = core.leader,
        commit = core.commit,
        applied = core.applied,
        membership = core.membership,
        failure = failure,
    )

    private fun fail(cause: String) {
        failure = RaftFailure.Failed(cause)
    }

    private companion object {
        private const val STORAGE: String = "storage"
        private const val MACHINE: String = "machine"
    }
}
