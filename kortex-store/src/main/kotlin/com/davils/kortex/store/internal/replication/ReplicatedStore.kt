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

package com.davils.kortex.store.internal.replication

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.map
import com.davils.kore.core.random.Entropy
import com.davils.kortex.raft.RaftFailure
import com.davils.kortex.raft.RaftNode
import com.davils.kortex.raft.Role
import com.davils.kortex.store.KeyRange
import com.davils.kortex.store.Lease
import com.davils.kortex.store.LeaseId
import com.davils.kortex.store.Limits
import com.davils.kortex.store.Operation
import com.davils.kortex.store.OperationResult
import com.davils.kortex.store.Revision
import com.davils.kortex.store.StoreConfiguration
import com.davils.kortex.store.StoreFailure
import com.davils.kortex.store.StoreStatus
import com.davils.kortex.store.Txn
import com.davils.kortex.store.TxnResult
import com.davils.kortex.store.WatchEvent
import com.davils.kortex.store.internal.Backend
import com.davils.kortex.store.internal.Engine
import com.davils.kortex.store.internal.Serialized
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.io.bytestring.ByteString
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource
import com.davils.kortex.raft.Limits as RaftLimits

private const val REQUEST_BYTES: Int = 16

private val FIRST_PAUSE: Duration = 10.milliseconds
private val LAST_PAUSE: Duration = 200.milliseconds

internal class ReplicatedStore(
    private val configuration: StoreConfiguration,
    private val timeSource: TimeSource.WithComparableMarks,
    private val entropy: Entropy,
    private val node: RaftNode,
) : Backend {
    private val serialized: Serialized = Serialized(Engine(configuration, timeSource))
    private val slots: ConcurrentHashMap<ByteString, Slot<*>> = ConcurrentHashMap()
    private var hasLed: Boolean = false

    override val isOpen: Boolean get() = serialized.isOpen

    override suspend fun range(operation: Operation.Range): Outcome<OperationResult.Range, StoreFailure> =
        afterRead { range(operation) }

    override suspend fun put(operation: Operation.Put): Outcome<OperationResult.Put, StoreFailure> =
        txn(Txn(compares = emptyList(), success = listOf(operation))).map { done ->
            done.results.filterIsInstance<OperationResult.Put>().single()
        }

    override suspend fun delete(operation: Operation.Delete): Outcome<OperationResult.Delete, StoreFailure> =
        txn(Txn(compares = emptyList(), success = listOf(operation))).map { done ->
            done.results.filterIsInstance<OperationResult.Delete>().single()
        }

    override suspend fun txn(txn: Txn): Outcome<TxnResult, StoreFailure> =
        proposed(Command.Write(request = newRequest(), txn = txn))

    override suspend fun compact(revision: Revision): Outcome<Revision, StoreFailure> =
        proposed(Command.Compact(request = newRequest(), revision = revision))

    override fun watch(range: KeyRange, startRevision: Revision?, isPreviousReturned: Boolean): Flow<WatchEvent> =
        serialized.watch(range = range, startRevision = startRevision, isPreviousReturned = isPreviousReturned)

    override suspend fun grant(ttl: Duration): Outcome<Lease, StoreFailure> = grantOwned(ttl = ttl, owner = null)

    override suspend fun keepAlive(lease: LeaseId): Outcome<Lease, StoreFailure> =
        proposed(Command.Renew(request = newRequest(), lease = lease))

    override suspend fun revoke(lease: LeaseId): Outcome<Revision, StoreFailure> =
        proposed(Command.Revoke(request = newRequest(), lease = lease))

    override suspend fun lease(lease: LeaseId): Outcome<Lease, StoreFailure> = afterRead { lease(lease) }

    override suspend fun status(): Outcome<StoreStatus, StoreFailure> = serialized.locked { Outcome.Success(status()) }

    override suspend fun grantOwned(ttl: Duration, owner: String?): Outcome<Lease, StoreFailure> {
        val isFitting = ttl in Limits.MIN_LEASE_TTL..Limits.MAX_LEASE_TTL
        if (!isFitting) return Outcome.Failure(StoreFailure.InvalidTtl)
        val lease = serialized.read { freeLeaseId(entropy) }
        val command = Command.Grant(request = newRequest(), lease = lease, ttl = ttl, owner = owner)
        return proposed(command)
    }

    override suspend fun ownerOf(lease: LeaseId): String? = serialized.read { ownerOf(lease) }

    override suspend fun expire(): Int {
        val isLeading = node.status.value.role == Role.Leader
        if (isLeading && !hasLed) serialized.read { extendAll() }
        hasLed = isLeading
        val known = serialized.read { due() }
        val due = known.takeIf { isLeading }.orEmpty()
        due.forEach { lease -> revoke(lease) }
        return due.size
    }

    override suspend fun close() {
        serialized.read { close() }
    }

    suspend fun apply(command: ByteString): ByteString {
        val decoded = ReplicationCodec.commandOf(command)
        decoded?.let { found ->
            serialized.read {
                val slot = slots[found.request]
                slot?.run(this)
                if (slot == null) found.executed(this)
            }
        }
        return ByteString()
    }

    suspend fun snapshot(): ByteString = serialized.read { ReplicationCodec.encode(image()) }

    suspend fun restore(snapshot: ByteString) {
        val image = ReplicationCodec.imageOf(snapshot)
        serialized.read { restore(image) }
    }

    private suspend fun <T> afterRead(block: Engine.() -> Outcome<T, StoreFailure>): Outcome<T, StoreFailure> {
        val outcome = persistently { node.read() }
        val failure = outcome.failureOrNull()?.let(::storeFailureOf)
        return failure?.let { found -> Outcome.Failure(found) } ?: serialized.locked(block)
    }

    private suspend fun <T> proposed(command: Command<T>): Outcome<T, StoreFailure> {
        val encoded = ReplicationCodec.encode(command)
        val limit = RaftLimits.MAX_ENTRY_BYTES.toLong()
        val refusal = StoreFailure.Closed.takeUnless { serialized.isOpen }
            ?: StoreFailure.TooLarge(limit).takeIf { encoded.size > limit }
        if (refusal != null) return Outcome.Failure(refusal)
        val slot = Slot(command)
        slots[command.request] = slot
        try {
            val outcome = persistently { node.propose(encoded) }
            val failure = outcome.failureOrNull()?.let(::storeFailureOf)
            return failure?.let { found -> Outcome.Failure(found) } ?: slot.done.await()
        } finally {
            slots.remove(command.request)
        }
    }

    private suspend fun <T> persistently(call: suspend () -> Outcome<T, RaftFailure>): Outcome<T, RaftFailure> {
        val started = timeSource.markNow()
        var pause = FIRST_PAUSE
        var outcome = call()
        while (isRetryable(outcome.failureOrNull()) && started.elapsedNow() < configuration.leaderWait) {
            delay(pause)
            pause = (pause * 2).coerceAtMost(LAST_PAUSE)
            outcome = call()
        }
        return outcome
    }

    private fun newRequest(): ByteString = ByteString(entropy.nextBytes(REQUEST_BYTES))
}

private fun isRetryable(failure: RaftFailure?): Boolean = failure is RaftFailure.NotLeader ||
    failure == RaftFailure.TransferInProgress ||
    failure == RaftFailure.Dropped

private fun storeFailureOf(failure: RaftFailure): StoreFailure =
    StoreFailure.Indeterminate.takeIf { failure == RaftFailure.Indeterminate } ?: StoreFailure.Unavailable
