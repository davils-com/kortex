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
import com.davils.kortex.store.Compare
import com.davils.kortex.store.Comparison
import com.davils.kortex.store.Key
import com.davils.kortex.store.KeyRange
import com.davils.kortex.store.KeyValue
import com.davils.kortex.store.LeaseId
import com.davils.kortex.store.Limits
import com.davils.kortex.store.Operation
import com.davils.kortex.store.OperationResult
import com.davils.kortex.store.Revision
import com.davils.kortex.store.StoreFailure
import com.davils.kortex.store.Txn
import com.davils.kortex.store.TxnResult
import com.davils.kortex.store.internal.replication.WireChange
import com.davils.kortex.store.internal.replication.WireHistory
import com.davils.kortex.store.internal.replication.WireImage
import com.davils.kortex.store.internal.replication.WireLease
import com.davils.kortex.store.internal.replication.WireVersion
import kotlinx.io.bytestring.ByteString
import java.util.TreeMap
import kotlin.time.Duration
import kotlin.time.Duration.Companion.nanoseconds

private const val NO_OWNER: Int = -1

internal class Mvcc(private val quotaBytes: Long, private val maxLeases: Int) {
    private val keys: TreeMap<ByteString, History> = TreeMap(::compareBytes)
    private val changes: ArrayDeque<Change> = ArrayDeque()
    private val leases: MutableMap<LeaseId, LeaseRecord> = linkedMapOf()

    var revision: Revision = Revision.FIRST
        private set

    var compacted: Revision = Revision.NONE
        private set

    var usedBytes: Long = 0L
        private set

    var liveKeys: Long = 0L
        private set

    val leaseCount: Int get() = leases.size

    val leaseRecords: Collection<LeaseRecord> get() = leases.values

    val changeCount: Int get() = changes.size

    fun range(operation: Operation.Range): Outcome<OperationResult.Range, StoreFailure> {
        val at = operation.revision ?: revision
        val refusal = refusalOf(
            at,
        ) ?: return Outcome.Success(rangeAt(operation = operation, at = at, header = revision))
        return Outcome.Failure(refusal)
    }

    fun txn(txn: Txn): Outcome<TxnResult, StoreFailure> {
        val isSucceeded = txn.compares.all(::holds)
        val operations = txn.success.takeIf { isSucceeded } ?: txn.failure
        val refusal = refusalOf(operations) ?: return Outcome.Success(applied(operations, isSucceeded))
        return Outcome.Failure(refusal)
    }

    fun compact(target: Revision): Outcome<Revision, StoreFailure> {
        val refusal = StoreFailure.FutureRevision(revision).takeIf { target > revision }
            ?: StoreFailure.Compacted(compacted).takeIf { target <= compacted }
        if (refusal != null) return Outcome.Failure(refusal)
        compactTo(target)
        return Outcome.Success(target)
    }

    fun changesFrom(start: Revision): List<Change> = changes.filter { change -> change.revision >= start }

    fun changesAfter(count: Int): List<Change> = changes.takeLast(count)

    fun grant(id: LeaseId, ttl: Duration, owner: String?): Outcome<LeaseRecord, StoreFailure> {
        if (leases.size >= maxLeases) return Outcome.Failure(StoreFailure.TooManyLeases(maxLeases))
        val record = LeaseRecord(id = id, ttl = ttl, owner = owner)
        leases[id] = record
        return Outcome.Success(record)
    }

    fun leaseOf(id: LeaseId): LeaseRecord? = leases[id]

    fun image(): WireImage {
        val positions = keys.keys.withIndex().associate { (position, key) -> key to position }
        val owners = leases.values.mapNotNull(LeaseRecord::owner).distinct()
        val ownerPositions = owners.withIndex().associate { (position, owner) -> owner to position }
        return WireImage(
            revision = revision.value,
            compacted = compacted.value,
            usedBytes = usedBytes,
            liveKeys = liveKeys,
            keys = keys.map { (key, history) ->
                WireHistory(
                    key = key.toByteArray(),
                    versions = history.versions.map(::versionOf),
                )
            },
            changes = changes.map { change ->
                WireChange(
                    revision = change.revision.value,
                    key = positions.getValue(change.key.bytes),
                )
            },
            owners = owners,
            leases = leases.values.map { record ->
                WireLease(
                    id = record.id.value,
                    ttl = record.ttl.inWholeNanoseconds,
                    owner = ownerPositions[record.owner] ?: NO_OWNER,
                    keys = record.keys.map(positions::getValue),
                )
            },
        )
    }

    fun restore(image: WireImage) {
        keys.clear()
        changes.clear()
        leases.clear()
        val ordered = image.keys.map { wire -> Key(ByteString(wire.key)) }
        image.keys.forEachIndexed { position, wire ->
            keys[ordered[position].bytes] = historyOf(
                ordered[position],
                wire,
            )
        }
        image.changes.forEach { wire ->
            val key = ordered[wire.key]
            val at = Revision(wire.revision)
            val (value, previous) = keys.getValue(key.bytes).changeAt(at)
            changes += Change(revision = at, key = key, value = value, previous = previous)
        }
        image.leases.forEach { wire ->
            val record = LeaseRecord(
                id = LeaseId(wire.id),
                ttl = wire.ttl.nanoseconds,
                owner = image.owners.getOrNull(wire.owner),
            )
            record.keys += wire.keys.map { position -> ordered[position].bytes }
            leases[record.id] = record
        }
        revision = Revision(image.revision)
        compacted = Revision(image.compacted)
        usedBytes = image.usedBytes
        liveKeys = image.liveKeys
    }

    fun revoke(id: LeaseId): Revision? {
        val record = leases[id] ?: return null
        val deletes = record.keys.toList().map { key -> Operation.Delete(KeyRange.Single(Key(key))) }
        applied(deletes, isSucceeded = true)
        leases.remove(id)
        return revision
    }

    private fun refusalOf(at: Revision): StoreFailure? = StoreFailure.FutureRevision(revision).takeIf { at > revision }
        ?: StoreFailure.Compacted(compacted).takeIf { at < compacted }

    private fun refusalOf(operations: List<Operation>): StoreFailure? {
        val conflict = conflictOf(operations)
        val unknown = operations.filterIsInstance<Operation.Put>().firstNotNullOfOrNull { put ->
            put.lease?.takeIf { lease -> lease !in leases }
        }
        val written = writtenBytesOf(operations)
        val isOverQuota = written > 0L && usedBytes + written > quotaBytes
        val ranged = operations.filterIsInstance<Operation.Range>().firstNotNullOfOrNull { range ->
            range.revision?.let(::refusalOf)
        }
        return conflict
            ?: unknown?.let(StoreFailure::LeaseNotFound)
            ?: StoreFailure.QuotaExceeded(used = usedBytes, quota = quotaBytes).takeIf { isOverQuota }
            ?: ranged
    }

    private fun applied(operations: List<Operation>, isSucceeded: Boolean): TxnResult {
        val next = Revision(revision.value + 1)
        val before = changes.size
        val pending = operations.map { operation -> apply(operation, next) }
        if (changes.size > before) revision = next
        val results = pending.map { result -> result(revision) }
        return TxnResult(revision = revision, isSucceeded = isSucceeded, results = results)
    }

    private fun apply(operation: Operation, next: Revision): (Revision) -> OperationResult = when (operation) {
        is Operation.Range -> ranged(rangeAt(operation = operation, at = operation.revision ?: next, header = revision))
        is Operation.Put -> written(put(operation, next)?.takeIf { operation.isPreviousReturned })
        is Operation.Delete -> deleted(delete(operation, next), isPreviousReturned = operation.isPreviousReturned)
    }

    private fun ranged(found: OperationResult.Range): (Revision) -> OperationResult = { settled ->
        OperationResult.Range(revision = settled, values = found.values, count = found.count, isMore = found.isMore)
    }

    private fun written(previous: KeyValue?): (Revision) -> OperationResult = { settled ->
        OperationResult.Put(settled, previous)
    }

    private fun deleted(values: List<KeyValue>, isPreviousReturned: Boolean): (Revision) -> OperationResult {
        val previous = values.takeIf { isPreviousReturned }.orEmpty()
        return { settled ->
            OperationResult.Delete(
                revision = settled,
                deleted = values.size.toLong(),
                previous = previous,
            )
        }
    }

    private fun put(operation: Operation.Put, next: Revision): KeyValue? {
        val key = operation.key.bytes
        val history = keys.getOrPut(key, ::History)
        val previous = history.current
        val written = KeyValue(
            key = operation.key,
            value = operation.value,
            createRevision = previous?.createRevision ?: next,
            modRevision = next,
            version = (previous?.version ?: 0L) + 1L,
            lease = operation.lease,
        )
        history.add(next, written)
        usedBytes += entryBytes(key = key, value = operation.value)
        if (previous == null) liveKeys += 1L
        previous?.lease?.let { lease -> leases.getValue(lease).keys.remove(key) }
        operation.lease?.let { lease -> leases.getValue(lease).keys.add(key) }
        changes += Change(revision = next, key = operation.key, value = written, previous = previous)
        return previous
    }

    private fun delete(operation: Operation.Delete, next: Revision): List<KeyValue> {
        val bounds = operation.range.bounds()
        val deleted = histories(bounds).mapNotNull { history -> history.current }
        deleted.forEach { previous ->
            val key = previous.key.bytes
            keys.getValue(key).add(next, null)
            usedBytes += entryBytes(key = key, value = null)
            liveKeys -= 1L
            previous.lease?.let { lease -> leases.getValue(lease).keys.remove(key) }
            changes += Change(revision = next, key = previous.key, value = null, previous = previous)
        }
        return deleted
    }

    private fun rangeAt(operation: Operation.Range, at: Revision, header: Revision): OperationResult.Range {
        val found = histories(operation.range.bounds()).mapNotNull { history -> history.at(at) }
        val shown = found.take(operation.limit).let { values -> fitting(values, operation) }
        val values = shown.takeUnless { operation.isCountOnly }.orEmpty()
        val count = found.size.toLong()
        return OperationResult.Range(
            revision = header,
            values = values,
            count = count,
            isMore = shown.size < found.size,
        )
    }

    private fun fitting(values: List<KeyValue>, operation: Operation.Range): List<KeyValue> {
        var bytes = 0L
        val shown = values.map { found -> found.takeIf { !operation.isKeysOnly } ?: withoutValue(found) }
        return shown.takeWhile { found ->
            bytes += entryBytes(key = found.key.bytes, value = found.value)
            bytes <= Limits.MAX_RANGE_BYTES
        }
    }

    private fun histories(bounds: Bounds): Collection<History> {
        val end = bounds.end ?: return keys.tailMap(bounds.start, true).values
        return keys.subMap(bounds.start, true, end, false).values
    }

    private fun holds(compare: Compare): Boolean {
        val current = keys[compare.key.bytes]?.current
        val order = when (compare) {
            is Compare.Value -> current?.let { found -> compareBytes(left = found.value, right = compare.value) }
            is Compare.Version -> (current?.version ?: 0L).compareTo(compare.version)
            is Compare.CreateRevision -> (current?.createRevision ?: Revision.NONE).compareTo(compare.revision)
            is Compare.ModRevision -> (current?.modRevision ?: Revision.NONE).compareTo(compare.revision)
            is Compare.Lease -> (current?.lease?.value ?: 0L).compareTo(compare.lease?.value ?: 0L)
        }
        return order != null && relates(order, compare.comparison)
    }

    private fun compactTo(target: Revision) {
        val emptied = mutableListOf<ByteString>()
        keys.forEach { (key, history) ->
            usedBytes -= history.compact(target) { value -> entryBytes(key = key, value = value?.value) }
            if (history.isEmpty) emptied += key
        }
        emptied.forEach(keys::remove)
        while (changes.firstOrNull()?.let { change -> change.revision <= target } == true) changes.removeFirst()
        compacted = target
    }
}

private fun relates(order: Int, comparison: Comparison): Boolean = when (comparison) {
    Comparison.Equal -> order == 0
    Comparison.NotEqual -> order != 0
    Comparison.Greater -> order > 0
    Comparison.Less -> order < 0
}

private fun withoutValue(found: KeyValue): KeyValue = KeyValue(
    key = found.key,
    value = ByteString(),
    createRevision = found.createRevision,
    modRevision = found.modRevision,
    version = found.version,
    lease = found.lease,
)

private fun versionOf(version: Pair<Revision, KeyValue?>): WireVersion {
    val (at, value) = version
    val written = value ?: return WireVersion(revision = at.value)
    return WireVersion(
        revision = at.value,
        value = written.value.toByteArray(),
        createRevision = written.createRevision.value,
        version = written.version,
        lease = written.lease?.value ?: 0L,
    )
}

private fun historyOf(key: Key, wire: WireHistory): History {
    val history = History()
    wire.versions.forEach { version -> history.add(Revision(version.revision), valueOf(key, version)) }
    return history
}

private fun valueOf(key: Key, version: WireVersion): KeyValue? {
    val bytes = version.value ?: return null
    val lease = version.lease.takeIf { found -> found > 0L }?.let(::LeaseId)
    return KeyValue(
        key = key,
        value = ByteString(bytes),
        createRevision = Revision(version.createRevision),
        modRevision = Revision(version.revision),
        version = version.version,
        lease = lease,
    )
}
