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

package com.davils.kortex.store.internal.api.fixture

import com.davils.kore.core.outcome.Outcome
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
import kotlinx.coroutines.flow.flowOf
import kotlin.time.Duration

internal class Failing(private val failure: StoreFailure) : StoreClient {
    private val refused: Outcome.Failure<StoreFailure> = Outcome.Failure(failure)

    override suspend fun range(operation: Operation.Range): Outcome<OperationResult.Range, StoreFailure> = refused

    override suspend fun put(operation: Operation.Put): Outcome<OperationResult.Put, StoreFailure> = refused

    override suspend fun delete(operation: Operation.Delete): Outcome<OperationResult.Delete, StoreFailure> = refused

    override suspend fun txn(txn: Txn): Outcome<TxnResult, StoreFailure> = refused

    override suspend fun compact(revision: Revision): Outcome<Revision, StoreFailure> = refused

    override fun watch(range: KeyRange, startRevision: Revision?, isPreviousReturned: Boolean): Flow<WatchEvent> =
        flowOf(WatchEvent.Cancelled(failure))

    override suspend fun grant(ttl: Duration): Outcome<Lease, StoreFailure> = refused

    override suspend fun keepAlive(lease: LeaseId): Outcome<Lease, StoreFailure> = refused

    override suspend fun revoke(lease: LeaseId): Outcome<Revision, StoreFailure> = refused

    override suspend fun lease(lease: LeaseId): Outcome<Lease, StoreFailure> = refused

    override suspend fun status(): Outcome<StoreStatus, StoreFailure> = refused
}
