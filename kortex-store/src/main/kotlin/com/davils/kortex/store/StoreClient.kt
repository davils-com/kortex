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

package com.davils.kortex.store

import com.davils.kore.core.outcome.Outcome
import kotlinx.coroutines.flow.Flow

/**
 * The store of key-value pairs in the manner of etcd: every write makes a new revision, every read sees one
 * revision as a whole, transactions compare and write at once, watches see every change from a revision on, and keys
 * bound to a lease end with it.
 *
 * Every call suspends and returns its failures as values. Implementations are thread-safe; the writes of one store
 * are linearizable.
 *
 * @since 1.0.0
 */
public interface StoreClient : LeaseClient {
    /**
     * Reads the keys of a range.
     *
     * @param operation what to read.
     * @return what the range holds, or [StoreFailure.Compacted] or [StoreFailure.FutureRevision] for a revision
     * the store no longer or not yet has.
     * @since 1.0.0
     */
    public suspend fun range(operation: Operation.Range): Outcome<OperationResult.Range, StoreFailure>

    /**
     * Writes a value under a key.
     *
     * @param operation what to write.
     * @return what was written, [StoreFailure.LeaseNotFound] for an unknown lease or [StoreFailure.QuotaExceeded].
     * @since 1.0.0
     */
    public suspend fun put(operation: Operation.Put): Outcome<OperationResult.Put, StoreFailure>

    /**
     * Deletes the keys of a range.
     *
     * @param operation what to delete.
     * @return what was deleted.
     * @since 1.0.0
     */
    public suspend fun delete(operation: Operation.Delete): Outcome<OperationResult.Delete, StoreFailure>

    /**
     * Runs a transaction.
     *
     * @param txn the transaction.
     * @return what it did, or why none of it ran, such as [StoreFailure.DuplicateKey].
     * @since 1.0.0
     */
    public suspend fun txn(txn: Txn): Outcome<TxnResult, StoreFailure>

    /**
     * Drops the history before [revision], so that no read and no watch can go back before it.
     *
     * @param revision the oldest revision to keep; not newer than the newest.
     * @return the revision the history now starts at, or [StoreFailure.Compacted] when it was already compacted
     * further, or [StoreFailure.FutureRevision].
     * @since 1.0.0
     */
    public suspend fun compact(revision: Revision): Outcome<Revision, StoreFailure>

    /**
     * Watches a range: a cold flow that, when collected, sees every change from [startRevision] on, or from the next
     * write without one, and ends with [WatchEvent.Cancelled] when the store refuses or ends it. A collector that
     * falls behind by more than the buffer of the store is ended with [StoreFailure.WatchOverflowed].
     *
     * @param range the keys.
     * @param startRevision the first revision to see, or null for the next write.
     * @param isPreviousReturned whether every event carries what the change replaced.
     * @return the changes.
     * @since 1.0.0
     */
    public fun watch(
        range: KeyRange,
        startRevision: Revision? = null,
        isPreviousReturned: Boolean = false,
    ): Flow<WatchEvent>

    /**
     * Reads the state of the store as a whole.
     *
     * @return the state.
     * @since 1.0.0
     */
    public suspend fun status(): Outcome<StoreStatus, StoreFailure>
}
