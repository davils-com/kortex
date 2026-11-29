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
import kotlinx.coroutines.flow.Flow
import kotlin.time.Duration
import kotlin.time.TimeSource

internal class LocalStore(
    configuration: StoreConfiguration,
    timeSource: TimeSource.WithComparableMarks,
    private val entropy: Entropy,
) : Backend {
    private val serialized: Serialized = Serialized(Engine(configuration, timeSource))

    override val isOpen: Boolean get() = serialized.isOpen

    override suspend fun range(operation: Operation.Range): Outcome<OperationResult.Range, StoreFailure> =
        serialized.locked { range(operation) }

    override suspend fun put(operation: Operation.Put): Outcome<OperationResult.Put, StoreFailure> =
        txn(Txn(compares = emptyList(), success = listOf(operation))).map { done ->
            done.results.filterIsInstance<OperationResult.Put>().single()
        }

    override suspend fun delete(operation: Operation.Delete): Outcome<OperationResult.Delete, StoreFailure> =
        txn(Txn(compares = emptyList(), success = listOf(operation))).map { done ->
            done.results.filterIsInstance<OperationResult.Delete>().single()
        }

    override suspend fun txn(txn: Txn): Outcome<TxnResult, StoreFailure> = serialized.locked { txn(txn) }

    override suspend fun compact(revision: Revision): Outcome<Revision, StoreFailure> =
        serialized.locked { compact(revision) }

    override fun watch(range: KeyRange, startRevision: Revision?, isPreviousReturned: Boolean): Flow<WatchEvent> =
        serialized.watch(range = range, startRevision = startRevision, isPreviousReturned = isPreviousReturned)

    override suspend fun grant(ttl: Duration): Outcome<Lease, StoreFailure> = grantOwned(ttl = ttl, owner = null)

    override suspend fun keepAlive(lease: LeaseId): Outcome<Lease, StoreFailure> = serialized.locked { renew(lease) }

    override suspend fun revoke(lease: LeaseId): Outcome<Revision, StoreFailure> = serialized.locked { revoke(lease) }

    override suspend fun lease(lease: LeaseId): Outcome<Lease, StoreFailure> = serialized.locked { lease(lease) }

    override suspend fun status(): Outcome<StoreStatus, StoreFailure> = serialized.locked { Outcome.Success(status()) }

    override suspend fun grantOwned(ttl: Duration, owner: String?): Outcome<Lease, StoreFailure> {
        val isFitting = ttl in Limits.MIN_LEASE_TTL..Limits.MAX_LEASE_TTL
        if (!isFitting) return Outcome.Failure(StoreFailure.InvalidTtl)
        return serialized.locked { grant(id = freeLeaseId(entropy), ttl = ttl, owner = owner) }
    }

    override suspend fun ownerOf(lease: LeaseId): String? = serialized.read { ownerOf(lease) }

    override suspend fun expire(): Int = serialized.read { expire() }

    override suspend fun close() {
        serialized.read { close() }
    }
}
