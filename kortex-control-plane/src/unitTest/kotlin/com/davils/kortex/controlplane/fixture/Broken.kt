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

package com.davils.kortex.controlplane.fixture

import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.store.Compare
import com.davils.kortex.store.Comparison
import com.davils.kortex.store.Key
import com.davils.kortex.store.KeyRange
import com.davils.kortex.store.Lease
import com.davils.kortex.store.LeaseId
import com.davils.kortex.store.Operation
import com.davils.kortex.store.OperationResult
import com.davils.kortex.store.Revision
import com.davils.kortex.store.StoreClient
import com.davils.kortex.store.StoreFailure
import com.davils.kortex.store.StoreStatus
import com.davils.kortex.store.Txn
import com.davils.kortex.store.TxnResult
import com.davils.kortex.store.WatchEvent
import kotlinx.coroutines.flow.Flow
import kotlin.time.Duration

private val NEVER: Key = Key.of("/never")

internal const val CONFLICT: String = "conflict"

internal class Broken(private val inner: StoreClient) : StoreClient {
    @Volatile
    var isBroken: Boolean = false

    @Volatile
    var failing: Set<String> = emptySet()

    @Volatile
    var rangesBeforeFailure: Int = Int.MAX_VALUE

    override suspend fun range(operation: Operation.Range): Outcome<OperationResult.Range, StoreFailure> {
        rangesBeforeFailure -= 1
        val isExhausted = rangesBeforeFailure < 0
        val refused: Outcome<OperationResult.Range, StoreFailure> = Outcome.Failure(StoreFailure.Unavailable)
        return refused.takeIf { isExhausted } ?: failing("range") { inner.range(operation) }
    }

    override suspend fun put(operation: Operation.Put): Outcome<OperationResult.Put, StoreFailure> = failing(
        "put",
    ) { inner.put(operation) }

    override suspend fun delete(operation: Operation.Delete): Outcome<OperationResult.Delete, StoreFailure> =
        failing("delete") { inner.delete(operation) }

    override suspend fun txn(txn: Txn): Outcome<TxnResult, StoreFailure> = failing("txn") {
        val never = Compare.Version(key = NEVER, comparison = Comparison.Greater, version = Long.MAX_VALUE)
        val conflicting = Txn(compares = txn.compares + never, success = txn.success, failure = txn.failure)
        inner.txn(conflicting.takeIf { CONFLICT in failing } ?: txn)
    }

    override suspend fun compact(revision: Revision): Outcome<Revision, StoreFailure> = failing(
        "compact",
    ) { inner.compact(revision) }

    override fun watch(range: KeyRange, startRevision: Revision?, isPreviousReturned: Boolean): Flow<WatchEvent> =
        inner.watch(range, startRevision, isPreviousReturned)

    override suspend fun status(): Outcome<StoreStatus, StoreFailure> = failing("status") { inner.status() }

    override suspend fun grant(ttl: Duration): Outcome<Lease, StoreFailure> = failing("grant") { inner.grant(ttl) }

    override suspend fun keepAlive(lease: LeaseId): Outcome<Lease, StoreFailure> = failing(
        "keepAlive",
    ) { inner.keepAlive(lease) }

    override suspend fun revoke(lease: LeaseId): Outcome<Revision, StoreFailure> = failing(
        "revoke",
    ) { inner.revoke(lease) }

    override suspend fun lease(lease: LeaseId): Outcome<Lease, StoreFailure> = failing("lease") { inner.lease(lease) }

    private suspend fun <T> failing(
        name: String,
        call: suspend () -> Outcome<T, StoreFailure>,
    ): Outcome<T, StoreFailure> {
        val isFailing = isBroken || name in failing
        return Outcome.Failure(StoreFailure.Unavailable).takeIf { isFailing } ?: call()
    }
}
