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

package com.davils.kortex.store.internal

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.map
import com.davils.kore.core.random.Entropy
import com.davils.kortex.store.Lease
import com.davils.kortex.store.LeaseId
import com.davils.kortex.store.Operation
import com.davils.kortex.store.OperationResult
import com.davils.kortex.store.Revision
import com.davils.kortex.store.StoreConfiguration
import com.davils.kortex.store.StoreFailure
import com.davils.kortex.store.StoreStatus
import com.davils.kortex.store.Txn
import com.davils.kortex.store.TxnResult
import com.davils.kortex.store.internal.replication.WireImage
import kotlin.time.ComparableTimeMark
import kotlin.time.Duration
import kotlin.time.TimeSource

private const val MAX_DRAWS: Int = 64

internal class Engine(
    private val configuration: StoreConfiguration,
    private val timeSource: TimeSource.WithComparableMarks,
) {
    private val mvcc: Mvcc = Mvcc(quotaBytes = configuration.quotaBytes, maxLeases = configuration.maxLeases)
    private val watchers: Watchers = Watchers(buffer = configuration.watchBuffer, limit = configuration.maxWatchers)
    private val deadlines: MutableMap<LeaseId, ComparableTimeMark> = linkedMapOf()

    var isClosed: Boolean = false
        private set

    fun range(operation: Operation.Range): Outcome<OperationResult.Range, StoreFailure> = mvcc.range(operation)

    fun txn(txn: Txn): Outcome<TxnResult, StoreFailure> = written { mvcc.txn(txn) }

    fun compact(revision: Revision): Outcome<Revision, StoreFailure> = mvcc.compact(revision)

    fun grant(id: LeaseId, ttl: Duration, owner: String?): Outcome<Lease, StoreFailure> {
        if (mvcc.leaseOf(id) != null) return Outcome.Failure(StoreFailure.Unavailable)
        return mvcc.grant(id = id, ttl = ttl, owner = owner).map { record ->
            deadlines[record.id] = timeSource.markNow() + ttl
            leaseOf(record)
        }
    }

    fun renew(lease: LeaseId): Outcome<Lease, StoreFailure> {
        val record = mvcc.leaseOf(lease) ?: return Outcome.Failure(StoreFailure.LeaseNotFound(lease))
        deadlines[lease] = timeSource.markNow() + record.ttl
        return Outcome.Success(leaseOf(record))
    }

    fun revoke(lease: LeaseId): Outcome<Revision, StoreFailure> = written {
        deadlines.remove(lease)
        mvcc.revoke(lease)?.let { revision -> Outcome.Success(revision) }
            ?: Outcome.Failure(StoreFailure.LeaseNotFound(lease))
    }

    fun lease(lease: LeaseId): Outcome<Lease, StoreFailure> =
        mvcc.leaseOf(lease)?.let { found -> Outcome.Success(leaseOf(found)) }
            ?: Outcome.Failure(StoreFailure.LeaseNotFound(lease))

    fun status(): StoreStatus = StoreStatus(
        revision = mvcc.revision,
        compacted = mvcc.compacted,
        usedBytes = mvcc.usedBytes,
        quotaBytes = configuration.quotaBytes,
        keys = mvcc.liveKeys,
        leases = mvcc.leaseCount,
        watchers = watchers.size,
    )

    fun ownerOf(lease: LeaseId): String? = mvcc.leaseOf(lease)?.owner

    fun due(): List<LeaseId> = deadlines.filterValues { deadline -> deadline.hasPassedNow() }.keys.toList()

    fun expire(): Int {
        val due = due()
        val before = mvcc.changeCount
        due.forEach { lease ->
            deadlines.remove(lease)
            mvcc.revoke(lease)
        }
        watchers.dispatch(mvcc.changesAfter(mvcc.changeCount - before))
        return due.size
    }

    fun extendAll() {
        val now = timeSource.markNow()
        mvcc.leaseRecords.forEach { record -> deadlines[record.id] = now + record.ttl }
    }

    fun freeLeaseId(entropy: Entropy): LeaseId {
        val drawn = generateSequence { entropy.nextLong() and Long.MAX_VALUE }.take(MAX_DRAWS)
        val free = drawn.firstOrNull { value -> value > 0L && mvcc.leaseOf(LeaseId(value)) == null }
        return LeaseId(checkNotNull(free) { "The randomness of the service repeats itself" })
    }

    fun open(bounds: Bounds, startRevision: Revision?, isPreviousReturned: Boolean): Opening {
        val start = startRevision ?: Revision(mvcc.revision.value + 1)
        val refusal = StoreFailure.Closed.takeIf { isClosed }
            ?: StoreFailure.Compacted(mvcc.compacted).takeIf { start <= mvcc.compacted }
        return refusal?.let(Opening::Refused) ?: opened(bounds, start, isPreviousReturned)
    }

    fun close(watcher: Watcher) {
        watchers.close(watcher)
    }

    fun close() {
        isClosed = true
        watchers.closeAll()
        deadlines.clear()
    }

    fun image(): WireImage = mvcc.image()

    fun restore(image: WireImage) {
        mvcc.restore(image)
        watchers.endAll(StoreFailure.Compacted(mvcc.compacted))
        deadlines.clear()
        extendAll()
    }

    private fun opened(bounds: Bounds, start: Revision, isPreviousReturned: Boolean): Opening {
        val watcher = watchers.open(bounds = bounds, start = start, isPreviousReturned = isPreviousReturned)
            ?: return Opening.Refused(StoreFailure.TooManyWatchers(watchers.limit))
        val seen = mvcc.changesFrom(start).filter(watcher::isSeeing)
        return Opening.Opened(watcher = watcher, replay = seen.map(watcher::eventOf))
    }

    private fun leaseOf(record: LeaseRecord): Lease {
        val remaining = -deadlines.getValue(record.id).elapsedNow()
        return Lease(
            id = record.id,
            ttl = record.ttl,
            remaining = remaining.coerceAtLeast(Duration.ZERO),
            keys = record.keys.size,
        )
    }

    private fun <T> written(block: () -> Outcome<T, StoreFailure>): Outcome<T, StoreFailure> {
        val before = mvcc.changeCount
        val outcome = block()
        watchers.dispatch(mvcc.changesAfter(mvcc.changeCount - before))
        compactIfDue()
        return outcome
    }

    private fun compactIfDue() {
        val retention = configuration.retention
        val kept = mvcc.revision.value - mvcc.compacted.value
        if (kept >= retention * 2) mvcc.compact(Revision(mvcc.revision.value - retention))
    }
}
